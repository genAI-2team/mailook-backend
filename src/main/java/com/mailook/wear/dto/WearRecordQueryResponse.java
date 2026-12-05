package com.mailook.wear.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

// 착용 기록 조회 결과를 팀의 공통 응답 형식으로 감싼다.
@JsonInclude(JsonInclude.Include.ALWAYS)
public record WearRecordQueryResponse(boolean success, Object data, Error error) {

    // 실패 원인은 코드와 사용자에게 보여줄 문구로 전달한다.
    public record Error(String code, String message) {
    }
}
