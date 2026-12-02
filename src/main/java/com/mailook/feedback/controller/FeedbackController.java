package com.mailook.feedback.controller;

import com.mailook.feedback.dto.FeedbackCreateRequest;
import com.mailook.feedback.dto.FeedbackCreateResponse;
import com.mailook.feedback.entity.Feedback;
import com.mailook.feedback.service.FeedbackService;
import com.mailook.global.exception.BusinessException;
import com.mailook.global.exception.ErrorCode;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

// 피드백 저장. 성향 정리 LLM은 아직 부르지 않는다.
@RestController
@RequestMapping("/api/feedbacks")
public class FeedbackController {

    private final FeedbackService feedbackService;

    public FeedbackController(FeedbackService feedbackService) {
        this.feedbackService = feedbackService;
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
        feedback.setUserId(loginUserId(jwt));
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
        return toResponse(feedbackService.create(feedback));
    }

    private FeedbackCreateResponse toResponse(Feedback saved) {
        FeedbackCreateResponse response = new FeedbackCreateResponse();
        if (saved == null) {
            return response;
        }
        response.setFeedbackId(saved.getFeedbackId());
        response.setOffsetType(saved.getOffsetType());
        return response;
    }

    private Long loginUserId(Jwt jwt) {
        if (jwt == null || !(jwt.getClaim("userId") instanceof Number userId)) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED, null);
        }
        return userId.longValue();
    }
}
