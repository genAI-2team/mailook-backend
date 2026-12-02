package com.mailook.feedback.dto;

import lombok.Data;
import lombok.NoArgsConstructor;

// 피드백 저장 결과. 보정 종류는 여기서 돌려주지 않는다.
@Data
@NoArgsConstructor
public class FeedbackCreateResponse {
    private Long feedbackId;
}
