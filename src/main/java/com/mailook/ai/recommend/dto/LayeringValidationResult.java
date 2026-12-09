package com.mailook.ai.recommend.dto;

import java.util.List;

import lombok.AllArgsConstructor;
import lombok.Getter;

// 도구 결과로 JSON 직렬화된다(accepted, errors).
@Getter
@AllArgsConstructor
public class LayeringValidationResult {
    private final boolean accepted;
    private final List<String> errors;
}
