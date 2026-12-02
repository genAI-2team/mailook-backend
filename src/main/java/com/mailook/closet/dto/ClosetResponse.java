package com.mailook.closet.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

public record ClosetResponse<T>(boolean success, T data, Error error) {
    public static <T> ClosetResponse<T> success(T data) {
        return new ClosetResponse<>(true, data, null);
    }

    public static ClosetResponse<Void> failure(String code, String message) {
        return new ClosetResponse<>(false, null, new Error(code, message));
    }

    // 기존 옷장 화면은 실패 응답의 최상위 message를 읽는다.
    @JsonProperty("message")
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public String legacyMessage() {
        return error == null ? null : error.message();
    }

    public record Error(String code, String message) {
    }
}
