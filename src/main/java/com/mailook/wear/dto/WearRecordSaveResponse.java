package com.mailook.wear.dto;

import java.time.LocalDate;

import lombok.AllArgsConstructor;
import lombok.Getter;

// 착용 기록 저장 결과. 새로 만들었든 덮어썼든 그날 기록 ID와 날짜를 돌려준다.
@Getter
@AllArgsConstructor
public class WearRecordSaveResponse {
    private Long wearRecordId;
    private LocalDate wornDate;
}
