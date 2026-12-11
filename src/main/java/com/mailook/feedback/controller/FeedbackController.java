package com.mailook.feedback.controller;

import com.mailook.feedback.dto.FeedbackCreateRequest;
import com.mailook.feedback.dto.FeedbackCreateResponse;
import com.mailook.feedback.entity.Feedback;
import com.mailook.feedback.service.FeedbackFollowUpService;
import com.mailook.feedback.service.FeedbackService;
import com.mailook.global.exception.BusinessException;
import com.mailook.global.security.LoginUser;
import com.mailook.global.exception.ErrorCode;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

// 피드백 저장. 저장이 커밋된 뒤에 성향 요약을 시작한다.
@RestController
@RequestMapping("/api/feedbacks")
public class FeedbackController {

    private final FeedbackService feedbackService;
    private final FeedbackFollowUpService feedbackFollowUpService;

    public FeedbackController(FeedbackService feedbackService, FeedbackFollowUpService feedbackFollowUpService) {
        this.feedbackService = feedbackService;
        this.feedbackFollowUpService = feedbackFollowUpService;
    }

    // 로그인한 사용자의 착용 기록에 피드백을 남긴다.
    // 멱등성 처리는 wearRecordId에서 UNIQUE로 한다.
    @PostMapping
    public FeedbackCreateResponse create(@AuthenticationPrincipal Jwt jwt,
                                         @RequestBody FeedbackCreateRequest request) {
        if (request == null || request.getWearRecordId() == null || request.getPreference() == null) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, null);
        }
        Feedback feedback = new Feedback();
        feedback.setUserId(LoginUser.userId(jwt));
        feedback.setWearRecordId(request.getWearRecordId());
        feedback.setPreference(request.getPreference());
        feedback.setSensation(request.getSensation());
        feedback.setBodyParts(request.getBodyParts());
        feedback.setWeatherFactors(request.getWeatherFactors());
        feedback.setDayContexts(request.getDayContexts());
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
        Feedback saved = feedbackService.save(feedback, request.getClothesTags());
        // [2026-12-11] 체질 요약과 다음 날 추천 미리 만들기를 비동기로 이어서 한다. 응답은 기다리지 않는다.
        feedbackFollowUpService.afterSave(feedback.getUserId(), feedback.getWearRecordId());
        return toResponse(saved);
    }

    private FeedbackCreateResponse toResponse(Feedback saved) {
        FeedbackCreateResponse response = new FeedbackCreateResponse();
        if (saved == null) {
            return response;
        }
        response.setFeedbackId(saved.getFeedbackId());
        return response;
    }

}
