package com.mailook.wear.dto;

import java.util.List;

import lombok.AllArgsConstructor;
import lombok.Getter;

/** 착용 기록 조회 결과를 공통 API 응답 형식으로 담는다. */
@Getter
@AllArgsConstructor
public class WearRecordResult {
    private final boolean success;
    private final List<WearRecordResponse> data;
    private final WearRecordError error;
}
