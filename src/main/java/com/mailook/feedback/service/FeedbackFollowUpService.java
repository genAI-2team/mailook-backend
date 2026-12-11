package com.mailook.feedback.service;

import java.time.LocalDate;

import com.mailook.preference.service.PreferenceSummaryService;
import com.mailook.recommend.service.RecommendationService;
import com.mailook.wear.entity.WearRecord;
import com.mailook.wear.service.WearRecordService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

// [2026-12-11] 피드백 저장 뒤에 이어서 하는 일. 체질 요약을 한 다음, 그 체질로 다음 날 추천을 미리 만든다.
// 둘 다 실패해도 피드백은 이미 저장됐으니 로그만 남긴다. 요약이 실패해도 추천은 만든다.
// 빠진 요약은 다음 피드백 때, 못 만든 추천은 다음 날 화면을 열 때 만들어진다.
@Service
@Slf4j
public class FeedbackFollowUpService {

    private final WearRecordService wearRecordService;
    private final PreferenceSummaryService preferenceSummaryService;
    private final RecommendationService recommendationService;

    public FeedbackFollowUpService(WearRecordService wearRecordService, PreferenceSummaryService preferenceSummaryService,
            RecommendationService recommendationService) {
        this.wearRecordService = wearRecordService;
        this.preferenceSummaryService = preferenceSummaryService;
        this.recommendationService = recommendationService;
    }

    @Async("feedbackTaskExecutor")
    public void afterSave(Long userId, Long wearRecordId) {
        if (userId == null) return;
        try {
            preferenceSummaryService.summarize(userId);
        } catch (RuntimeException e) {
            log.warn("요약 중단 userId={} error={}", userId, e.getClass().getSimpleName(), e);
        }
        if (wearRecordId == null) return;
        try {
            // 기준은 입은 날 다음 날이다. 피드백을 다음 날 늦게 쓰면 그날(오늘) 추천이 대상이 된다.
            // 입은 날은 피드백 저장과 같은 방식으로 착용 기록에서 읽는다.
            WearRecord wearRecord = wearRecordService.findOwned(userId, wearRecordId);
            if (wearRecord == null || wearRecord.getWornDate() == null) return;
            LocalDate nextDate = wearRecord.getWornDate().plusDays(1);
            recommendationService.prepareRecommendation(userId, nextDate);
        } catch (RuntimeException e) {
            log.warn("다음 날 추천 미리 만들기 실패 userId={} wearRecordId={} error={}", userId, wearRecordId,
                    e.getClass().getSimpleName(), e);
        }
    }
}
