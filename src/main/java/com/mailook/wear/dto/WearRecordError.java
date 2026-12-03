package com.mailook.wear.dto;

import lombok.AllArgsConstructor;
import lombok.Getter;

/** 착용 기록 API 오류의 코드와 메시지를 담는다. */
@Getter
@AllArgsConstructor
public class WearRecordError {
    private final String code;
    private final String message;
}
