package com.mailook.feedback.service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import com.mailook.feedback.dao.FeedbackDao;
import com.mailook.feedback.dto.FeedbackCreateRequest.ClothesTagChange;
import com.mailook.feedback.entity.Feedback;
import com.mailook.global.enums.WeatherMoment;
import com.mailook.global.exception.BusinessException;
import com.mailook.global.exception.ErrorCode;
import com.mailook.preference.entity.Preference;
import com.mailook.place.entity.Pupdate;
import com.mailook.place.service.RouteService;
import com.mailook.preference.service.PreferenceService;
import com.mailook.recommend.entity.Recommendation;
import com.mailook.recommend.entity.RecommendationWeather;
import com.mailook.recommend.service.RecommendationQueryService;
import com.mailook.wear.entity.WearRecord;
import com.mailook.wear.service.WearRecordService;
import com.mailook.warmth.service.WarmthCalculator;
import com.mailook.weather.dto.OutdoorMoment;
import com.mailook.weather.entity.WeatherSnapshot;
import com.mailook.weather.enums.WeatherKind;
import com.mailook.weather.service.OutdoorMomentService;
import com.mailook.weather.service.WeatherService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

// 피드백 저장의 흐름을 맡는다. 검사, 기준 시점(추천이 있으면 추천의 기준 시점, 없으면 그날 바깥 시점에서 계산), 관측 날씨(실패하면 예보)를 준비한 뒤 저장은 FeedbackWriter에 맡긴다.
@Service
@Slf4j
public class FeedbackService {

    private static final int RECOMMENDATION_FEEDBACK_LIMIT = 21;

    private final FeedbackDao feedbackDao;
    private final WeatherService weatherService;
    private final OutdoorMomentService outdoorMomentService;
    private final RouteService routeService;
    private final WarmthCalculator warmthCalculator;
    private final PreferenceService preferenceService;
    private final FeedbackWriter feedbackWriter;
    private final WearRecordService wearRecordService;
    private final RecommendationQueryService recommendationQueryService;

    public FeedbackService(FeedbackDao feedbackDao, WeatherService weatherService,
            OutdoorMomentService outdoorMomentService, RouteService routeService,
            WarmthCalculator warmthCalculator, PreferenceService preferenceService,
            FeedbackWriter feedbackWriter, WearRecordService wearRecordService,
            RecommendationQueryService recommendationQueryService) {
        this.feedbackDao = feedbackDao;
        this.weatherService = weatherService;
        this.outdoorMomentService = outdoorMomentService;
        this.routeService = routeService;
        this.warmthCalculator = warmthCalculator;
        this.preferenceService = preferenceService;
        this.feedbackWriter = feedbackWriter;
        this.wearRecordService = wearRecordService;
        this.recommendationQueryService = recommendationQueryService;
    }

    // 추위·더위 성향 판단의 근거로 사용할 최근 피드백을 최신순으로 가져온다.
    // sensation(추웠음/더웠음), preference(더 따뜻하게/더 가볍게), 메모 등을 그대로 전달한다.
    // 기록이 없으면 성향을 임의로 단정하지 않고 빈 목록을 반환한다.
    public List<Feedback> getRecommendationFeedback(Long userId) {
        List<Feedback> feedbacks = feedbackDao.selectRecentByUser(userId, RECOMMENDATION_FEEDBACK_LIMIT);
        return feedbacks == null ? List.of() : List.copyOf(feedbacks);
    }

    // 착용 기록 하나에 피드백 하나를 남긴다. 이미 있으면 다시 저장하지 않는다.
    // 관측 날씨 조회는 저장 트랜잭션 밖에서 한다. 실패하면 예보 스냅샷으로 저장한다.
    public Feedback save(Feedback feedback, List<ClothesTagChange> clothesTags) {
        WearRecord wearRecord = wearRecordService.findOwned(feedback.getUserId(), feedback.getWearRecordId());
        if (wearRecord == null) {
            throw new BusinessException(ErrorCode.WEAR_RECORD_NOT_FOUND, null);
        }
        if (feedbackDao.existsByWearRecordId(feedback.getWearRecordId())) {
            throw new BusinessException(ErrorCode.FEEDBACK_ALREADY_EXISTS, null);
        }
        Recommendation recommendation = wearRecord.getRecommendationId() == null
                ? null
                : recommendationQueryService.findOwned(feedback.getUserId(), wearRecord.getRecommendationId());
        // 몸 상태가 안 좋은 날은 추천이 있는 경우에만 저장하지 않는다.
        if (recommendation != null && recommendation.isUnwell()) {
            return null;
        }
        List<Double> clos = wearRecordService.findClos(wearRecord.getWearRecordId());
        if (clos.isEmpty()) {
            throw new BusinessException(ErrorCode.FEEDBACK_CLO_MISSING, null);
        }

        Baseline baseline = recommendation == null
                ? directBaseline(feedback, wearRecord.getWornDate())
                : recommendationBaseline(recommendation);
        if (baseline == null) {
            throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND,
                    "착용 기록의 기준 시점을 찾지 못했습니다.", null);
        }

        feedback.setMoment(baseline.moment);
        feedback.setPlaceId(baseline.placeId);
        feedback.setWeatherSnapshotId(observedOrForecast(feedback, baseline.forecast));
        return feedbackWriter.save(feedback, clothesTags);
    }

    private Baseline recommendationBaseline(Recommendation recommendation) {
        RecommendationWeather deciding = recommendationQueryService.findDecidingWeather(
                recommendation.getUserId(), recommendation.getRecommendationId());
        WeatherSnapshot forecast = deciding == null || deciding.getWeatherSnapshotId() == null
                ? null
                : weatherService.findById(deciding.getWeatherSnapshotId());
        if (deciding == null || deciding.getMoment() == null || deciding.getPlaceId() == null
                || forecast == null || forecast.getForecastAt() == null || forecast.getWeatherSnapshotId() == null) {
            return null;
        }
        return new Baseline(deciding.getMoment(), deciding.getPlaceId(), forecast);
    }

    // 추천이 없는 날. 그날 바깥 시점을 만들고, 추천과 같은 규칙으로 기준 시점 하나를 고른다.
    private Baseline directBaseline(Feedback feedback, LocalDate wornDate) {
        if (wornDate == null) {
            return null;
        }
        List<Pupdate> route = routeService.getRoute(feedback.getUserId(), wornDate, null);
        List<OutdoorMoment> moments = outdoorMomentService.build(feedback.getUserId(), wornDate, route);
        if (moments == null || moments.isEmpty()) {
            return null;
        }
        Preference preference = preferenceService.getPreference(feedback.getUserId());
        OutdoorMoment picked = warmthCalculator.decidingMoment(
                moments, preference.getColdOffset(), preference.getHeatOffset());
        if (picked.getMoment() == null || picked.getPlaceId() == null
                || picked.getNx() == null || picked.getNy() == null || picked.getForecastAt() == null) {
            return null;
        }
        WeatherSnapshot forecast = weatherService.getSnapshot(
                picked.getNx(), picked.getNy(), picked.getForecastAt(), WeatherKind.FORECAST, LocalDateTime.now());
        if (forecast == null || forecast.getWeatherSnapshotId() == null || forecast.getForecastAt() == null) {
            return null;
        }
        return new Baseline(picked.getMoment(), picked.getPlaceId(), forecast);
    }

    private Long observedOrForecast(Feedback feedback, WeatherSnapshot forecast) {
        try {
            WeatherSnapshot observed = weatherService.getSnapshot(
                    forecast.getNx(), forecast.getNy(), forecast.getForecastAt(),
                    WeatherKind.OBSERVED, LocalDateTime.now());
            if (observed != null && observed.getWeatherSnapshotId() != null) {
                return observed.getWeatherSnapshotId();
            }
            log.warn("관측 날씨 조회 실패, 예보로 저장 userId={} wearRecordId={} error={}",
                    feedback.getUserId(), feedback.getWearRecordId(), "null");
        } catch (RuntimeException exception) {
            log.warn("관측 날씨 조회 실패, 예보로 저장 userId={} wearRecordId={} error={}",
                    feedback.getUserId(), feedback.getWearRecordId(), exception.getClass().getSimpleName(), exception);
        }
        return forecast.getWeatherSnapshotId();
    }

    private static final class Baseline {
        private final WeatherMoment moment;
        private final Long placeId;
        private final WeatherSnapshot forecast;

        private Baseline(WeatherMoment moment, Long placeId, WeatherSnapshot forecast) {
            this.moment = moment;
            this.placeId = placeId;
            this.forecast = forecast;
        }
    }
}
