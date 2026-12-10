package com.mailook.feedback.service;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import com.mailook.closet.service.ClothesService;
import com.mailook.feedback.dao.FeedbackDao;
import com.mailook.feedback.dto.FeedbackCreateRequest.ClothesTagChange;
import com.mailook.feedback.entity.Feedback;
import com.mailook.global.exception.BusinessException;
import com.mailook.global.exception.ErrorCode;
import com.mailook.preference.service.PreferenceService;
import com.mailook.wear.service.WearRecordService;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 피드백 저장 단계. 관측 날씨 조회 같은 외부 호출을 트랜잭션 밖에 두려고 별도 빈으로 분리했다(같은 클래스 안 호출은 @Transactional이 걸리지 않는다).
// 검사는 FeedbackService가 하고, 여기서는 받은 값을 한 트랜잭션으로 저장만 한다. 성향 요약의 PreferenceSummaryWriter와 같은 구조다.
@Service
public class FeedbackWriter {

    private final FeedbackDao feedbackDao;
    private final PreferenceService preferenceService;
    private final WearRecordService wearRecordService;
    private final ClothesService clothesService;

    public FeedbackWriter(FeedbackDao feedbackDao, PreferenceService preferenceService,
            WearRecordService wearRecordService, ClothesService clothesService) {
        this.feedbackDao = feedbackDao;
        this.preferenceService = preferenceService;
        this.wearRecordService = wearRecordService;
        this.clothesService = clothesService;
    }

    @Transactional
    public Feedback save(Feedback feedback, List<ClothesTagChange> clothesTags) {
        try {
            feedbackDao.insertFeedback(feedback);
        } catch (DuplicateKeyException e) {
            throw new BusinessException(ErrorCode.FEEDBACK_ALREADY_EXISTS, e);
        }
        insertChildren(feedback);
        replaceWornClothesTags(feedback.getUserId(), feedback.getWearRecordId(), clothesTags);
        preferenceService.increaseFeedbackCount(feedback.getUserId());
        return feedback;
    }

    // 이 기록에 있는 옷만 상황 태그를 바꾼다. tags가 null이면 그 옷은 그대로 둔다.
    private void replaceWornClothesTags(long userId, long wearRecordId, List<ClothesTagChange> clothesTags) {
        if (clothesTags == null || clothesTags.isEmpty()) {
            return;
        }
        Set<Long> wornIds = new HashSet<>(wearRecordService.findClothesIds(wearRecordId));
        for (ClothesTagChange change : clothesTags) {
            if (change == null || change.getTags() == null) {
                continue;
            }
            if (change.getClothesId() == null || !wornIds.contains(change.getClothesId())) {
                throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "착용 기록에 없는 옷입니다.", null);
            }
            clothesService.replaceTags(userId, change.getClothesId(), change.getTags());
        }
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
}
