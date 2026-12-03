package com.mailook.ai.classify.dto;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

// 프롬프트에 넣는 세부 종류. 저장값과 AI 판단 기준이다.
@Getter
@RequiredArgsConstructor
public class SubType {
    private final String value;
    private final String guide;
}
