package com.mailook.feedback.service;

import java.time.LocalDateTime;
import java.util.List;
import com.mailook.feedback.dao.FeedbackDao;
import com.mailook.feedback.dto.FeedbackCreateRequest;
import com.mailook.feedback.dto.FeedbackCreateResponse;
import com.mailook.feedback.dto.FeedbackWearContext;
import com.mailook.feedback.entity.Feedback;
import com.mailook.global.exception.BusinessException;
import com.mailook.global.exception.ErrorCode;
import com.mailook.warmth.service.WarmthCalculator;
import com.mailook.weather.entity.WeatherSnapshot;
import com.mailook.weather.enums.WeatherKind;
import com.mailook.weather.service.WeatherService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 피드백 저장. 관측 날씨와 이날 보정값까지 처리한다.
// 성향의 추위·더위 숫자는 바꾸지 않는다. 그 반영은 성향 정리에서 한다.
@Service
public class FeedbackService {

    private final FeedbackDao feedbackDao;
    private final WeatherService weatherService;
    private final WarmthCalculator warmthCalculator;
    private final DeviationCalculator deviationCalculator;

    public FeedbackService(FeedbackDao feedbackDao, WeatherService weatherService,
                           WarmthCalculator warmthCalculator, DeviationCalculator deviationCalculator) {
        this.feedbackDao = feedbackDao;
        this.weatherService = weatherService;
        this.warmthCalculator = warmthCalculator;
        this.deviationCalculator = deviationCalculator;
    }

    // 착용 기록 하나에 피드백 하나를 남긴다. 이미 있으면 다시 저장하지 않는다.
    @Transactional
    public FeedbackCreateResponse create(Long userId, FeedbackCreateRequest request) {
        if (userId == null || request == null || request.getWearRecordId() == null || request.getPreference() == null) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, null);
        }
        FeedbackWearContext context = feedbackDao.selectWearContext(userId, request.getWearRecordId());
        if (context == null) {
            throw new BusinessException(ErrorCode.WEAR_RECORD_NOT_FOUND, null);
        }
        if (feedbackDao.existsByWearRecordId(request.getWearRecordId())) {
            throw new BusinessException(ErrorCode.FEEDBACK_ALREADY_EXISTS, null);
        }
        // 몸 상태가 안 좋은 날은 피드백을 저장하지 않는다.
        if (context.isUnwell()) {
            return new FeedbackCreateResponse();
        }
        // 추천이 없으면 기준 시점의 장소와 예보가 없어서 저장하지 않는다.
        if (context.getMoment() == null || context.getPlaceId() == null
                || context.getNx() == null || context.getNy() == null || context.getForecastAt() == null) {
            throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND,
                    "착용 기록의 기준 시점을 찾지 못했습니다.", null);
        }
        // 입은 옷의 clo가 없으면 무엇을 입었는지 몰라 저장하지 않는다.
        List<Double> clos = feedbackDao.selectClosByWearRecord(request.getWearRecordId());
        if (clos == null || clos.isEmpty()) {
            throw new BusinessException(ErrorCode.FEEDBACK_CLO_MISSING, null);
        }

        WeatherSnapshot observed = weatherService.getSnapshot(
                context.getNx(), context.getNy(), context.getForecastAt(), WeatherKind.OBSERVED, LocalDateTime.now());

        Feedback feedback = new Feedback();
        feedback.setUserId(userId);
        feedback.setWearRecordId(request.getWearRecordId());
        feedback.setPreference(request.getPreference());
        feedback.setSensation(request.getSensation());
        // 기타 피드백 메모를 공백 제거 처리함
        String memo = request.getMemo();
        if (memo != null) {
            memo = memo.trim();
            if (memo.isEmpty()) {
                memo = null;
            } else if (memo.length() > 200) {
                throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, null);
            }
        }
        feedback.setMemo(memo);
        feedback.setMoment(context.getMoment());
        feedback.setPlaceId(context.getPlaceId());
        feedback.setWeatherSnapshotId(observed.getWeatherSnapshotId());
        feedback.setBodyParts(request.getBodyParts());
        feedback.setWeatherFactors(request.getWeatherFactors());
        feedback.setDayContexts(request.getDayContexts());
        feedbackDao.insertFeedback(feedback);
        insertChildren(feedback);

        return learn(feedback, observed.getFeelsLike(), clos);
    }

    private void insertChildren(Feedback feedback) {
        if (feedback.getBodyParts() != null && !feedback.getBodyParts().isEmpty()) {
            feedbackDao.insertBodyParts(feedback.getFeedbackId(), feedback.getBodyParts());
        }
        if (feedback.getWeatherFactors() != null && !feedback.getWeatherFactors().isEmpty()) {
            feedbackDao.insertWeatherFactors(feedback.getFeedbackId(), feedback.getWeatherFactors());
        }
        if (feedback.getDayContexts() != null && !feedback.getDayContexts().isEmpty()) {
            feedbackDao.insertDayContexts(feedback.getFeedbackId(), feedback.getDayContexts());
        }
    }

    // 체감 18~22°(적용 비율 0.5 미만)는 저장만 하고 offsetType을 비운다.
    // 성향 숫자는 여기서 바꾸지 않는다.
    private FeedbackCreateResponse learn(Feedback feedback, double feelsLike, List<Double> clos) {
        FeedbackCreateResponse response = new FeedbackCreateResponse();
        response.setFeedbackId(feedback.getFeedbackId());

        Double correction = deviationCalculator.correction(
                feelsLike, warmthCalculator.calcOutfitClo(clos), feedback.getPreference());
        if (correction == null) {
            return response;
        }
        response.setOffsetType(deviationCalculator.offsetType(feelsLike));
        return response;
    }

    // TODO 성향 정리를 붙일 때 PreferenceService와 아래 최근 5개 보정을 다시 넣는다.
    // 기준 시각 이전은 빼며, 최신순이라 맨 앞이 방금 저장한 피드백이다.
    // private static final int RECENT_LIMIT = 5;
    // private List<Double> recentCorrections(Long userId, String type) {
    //     List<FeedbackSample> samples = feedbackDao.selectLearningSamples(userId);
    //     List<Double> recent = new ArrayList<>();
    //     if (samples == null) {
    //         return recent;
    //     }
    //     LocalDateTime countSince = preferenceService.offsetCountSince(userId, type);
    //     for (FeedbackSample sample : samples) {
    //         if (sample.getCreatedAt() == null || !sample.getCreatedAt().isAfter(countSince)) {
    //             continue;
    //         }
    //         // 몸 상태가 안 좋은 날의 행이 이미 있으면 보정에 넣지 않는다.
    //         if (sample.isUnwell() || sample.getPreference() == null) {
    //             continue;
    //         }
    //         if (!type.equals(deviationCalculator.offsetType(sample.getFeelsLike()))) {
    //             continue;
    //         }
    //         List<Double> clos = sample.getClos();
    //         if (clos == null || clos.isEmpty()) {
    //             continue;
    //         }
    //         Double correction = deviationCalculator.correction(
    //                 sample.getFeelsLike(), warmthCalculator.calcOutfitClo(clos), sample.getPreference());
    //         if (correction == null) {
    //             continue;
    //         }
    //         recent.add(correction);
    //         if (recent.size() == RECENT_LIMIT) {
    //             break;
    //         }
    //     }
    //     return recent;
    // }
}
