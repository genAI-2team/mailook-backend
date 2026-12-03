package com.mailook.closet.dto;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 옷장 API 실패 응답의 error 필드에 오류 코드와 메시지를 담는다.
 * 공통 GlobalExceptionHandler의 응답 본문에는 message만 있으므로,
 * 옷장 API는 팀 공통 응답 형식에 맞춰 error 안에 code와 message를 함께 담는다.
 * 이 DTO는 응답에 들어갈 값만 보관한다.
 */
@Getter
@AllArgsConstructor
public class ClosetErrorResponse {
    private final String code;
    private final String message;
}
