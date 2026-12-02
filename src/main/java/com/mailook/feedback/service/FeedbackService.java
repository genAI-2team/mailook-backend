package com.mailook.feedback.service;

import java.time.LocalDateTime;
import java.util.List;
import com.mailook.feedback.dao.FeedbackDao;
import com.mailook.feedback.entity.Feedback;
import com.mailook.global.exception.BusinessException;
import com.mailook.global.exception.ErrorCode;
import com.mailook.recommend.entity.Recommendation;
import com.mailook.recommend.entity.RecommendationWeather;
import com.mailook.weather.entity.WeatherSnapshot;
import com.mailook.weather.enums.WeatherKind;
import com.mailook.weather.service.WeatherService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 피드백 저장. 관측 날씨까지 기록한다.
// 성향의 추위·더위 숫자는 바꾸지 않는다. 그 반영은 성향 정리에서 한다.
@Service
public class FeedbackService {

    private final FeedbackDao feedbackDao;
    private final WeatherService weatherService;

    public FeedbackService(FeedbackDao feedbackDao, WeatherService weatherService) {
        this.feedbackDao = feedbackDao;
        this.weatherService = weatherService;
    }

    // 착용 기록 하나에 피드백 하나를 남긴다. 이미 있으면 다시 저장하지 않는다.
    @Transactional
    public Feedback create(Feedback feedback) {
        if (!feedbackDao.existsOwnedWearRecord(feedback.getUserId(), feedback.getWearRecordId())) {
            throw new BusinessException(ErrorCode.WEAR_RECORD_NOT_FOUND, null);
        }
        if (feedbackDao.existsByWearRecordId(feedback.getWearRecordId())) {
            throw new BusinessException(ErrorCode.FEEDBACK_ALREADY_EXISTS, null);
        }
        Recommendation recommendation = feedbackDao.selectRecommendationByWear(
                feedback.getUserId(), feedback.getWearRecordId());
        // 몸 상태가 안 좋은 날은 피드백을 저장하지 않는다.
        if (recommendation != null && recommendation.isUnwell()) {
            return null;
        }
        RecommendationWeather deciding = recommendation == null
                ? null
                : feedbackDao.selectDecidingWeather(recommendation.getRecommendationId());
        WeatherSnapshot forecast = deciding == null || deciding.getWeatherSnapshotId() == null
                ? null
                : feedbackDao.selectForecastSnapshot(deciding.getWeatherSnapshotId());
        // 추천이 없으면 기준 시점의 장소와 예보가 없어서 저장하지 않는다.
        if (deciding == null || deciding.getMoment() == null || deciding.getPlaceId() == null
                || forecast == null || forecast.getForecastAt() == null) {
            throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND,
                    "착용 기록의 기준 시점을 찾지 못했습니다.", null);
        }
        // 입은 옷의 clo가 없으면 무엇을 입었는지 몰라 저장하지 않는다.
        List<Double> clos = feedbackDao.selectClosByWearRecord(feedback.getWearRecordId());
        if (clos == null || clos.isEmpty()) {
            throw new BusinessException(ErrorCode.FEEDBACK_CLO_MISSING, null);
        }

        WeatherSnapshot observed = weatherService.getSnapshot(
                forecast.getNx(), forecast.getNy(), forecast.getForecastAt(), WeatherKind.OBSERVED, LocalDateTime.now());

        feedback.setMoment(deciding.getMoment());
        feedback.setPlaceId(deciding.getPlaceId());
        feedback.setWeatherSnapshotId(observed.getWeatherSnapshotId());
        feedbackDao.insertFeedback(feedback);
        insertChildren(feedback);
        return feedback;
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

    // TODO 성향 정리를 붙일 때 PreferenceService와 최근 5개 보정을 다시 넣는다.
    // 피드백, 관측 스냅샷, 추천은 엔티티로 다시 읽는다. 기준 시각 이전은 세지 않는다.
}
