package com.mailook.ai.recommend.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

// [2026-12-11] 코디 설명 LLM이 조합의 챙겨 갈 것(BRING)마다 붙이는 짧은 이유. LLM 응답을 역직렬화한다.
@Data
@NoArgsConstructor
@AllArgsConstructor
public class BringReason {
    private Long clothesId;
    private String reason;
}
