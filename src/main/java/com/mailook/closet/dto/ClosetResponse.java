package com.mailook.closet.dto;

import lombok.AllArgsConstructor;
import lombok.Getter;

/** 옷장과 보관 위치 API의 성공 여부, 결과 데이터, 오류 정보를 담는다. */
@Getter
@AllArgsConstructor
public class ClosetResponse {
    private final boolean success;
    private final Object data;
    private final ClosetErrorResponse error;
}
