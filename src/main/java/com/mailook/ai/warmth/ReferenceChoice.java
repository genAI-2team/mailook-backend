package com.mailook.ai.warmth;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

// 보온 근거 선택 LLM 응답. 맞는 근거가 없으면 referenceId는 NONE이다.
@Getter
@Setter
@NoArgsConstructor
public class ReferenceChoice {
    private String referenceId; // 고른 근거의 id
    private String reason;      // 고른 이유 한 문장
}
