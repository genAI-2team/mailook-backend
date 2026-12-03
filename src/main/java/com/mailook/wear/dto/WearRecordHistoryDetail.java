package com.mailook.wear.dto;

import java.math.BigDecimal;

import com.mailook.feedback.enums.PreferenceChoice;

import lombok.Getter;
import lombok.Setter;

/** 착용 기록에 연결된 옷, 피드백, 체감온도를 조회한 결과 한 행이다. */
@Getter
@Setter
public class WearRecordHistoryDetail {
    private Long wearRecordId;
    private Long clothesId;
    private String clothesName;
    private PreferenceChoice feedbackPreference;
    private String feedbackMemo;
    private BigDecimal feelsLike;
}
