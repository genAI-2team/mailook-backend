package com.mailook.wear.entity;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

import com.mailook.feedback.enums.PreferenceChoice;
import com.mailook.global.enums.Situation;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** wear_records 테이블의 착용 기록 한 건을 담는다. */
@Getter
@Setter
@NoArgsConstructor
public class WearRecord {
    private Long wearRecordId;
    private Long userId;
    private Long recommendationId; // 직접 고른 옷이면 null
    private LocalDate wornDate; // 사용자가 옷을 입은 날짜
    private Situation situation;
    private LocalDateTime createdAt;

    // 착용 기록 상세 조회에서만 채우는 조인 결과다.
    private Long clothesId;
    private String clothesName;
    private PreferenceChoice feedbackPreference;
    private String feedbackMemo;
    private BigDecimal feelsLike;
}
