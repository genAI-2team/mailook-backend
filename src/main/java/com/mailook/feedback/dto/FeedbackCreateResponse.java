package com.mailook.feedback.dto;

import lombok.Data;
import lombok.NoArgsConstructor;

// 피드백 저장 결과. offsetType이 없으면 이번 피드백은 보정 후보에 넣지 않은 것이다.
// 성향의 추위·더위 숫자는 이 응답에서 바꾸지 않는다.
@Data
@NoArgsConstructor
public class FeedbackCreateResponse {
    private Long feedbackId;
    private String offsetType;
}
