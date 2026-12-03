package com.mailook.wear.dto;

import java.util.List;

import lombok.AllArgsConstructor;
import lombok.Getter;

// 착용 기록 목록 응답. data로 나간다.
@Getter
@AllArgsConstructor
public class WearRecordListResponse {
    private final List<WearRecordResponse> items;
    private final int page;
    private final int size;
    private final long total;
}
