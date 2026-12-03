package com.mailook.wear.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import com.mailook.feedback.enums.PreferenceChoice;
import com.mailook.wear.enums.InnerLevel;

import lombok.Getter;
import lombok.Setter;

/** 착용 기록 목록에서 하루치 옷, 피드백, 관측 정보를 담는다. */
@Getter
@Setter
public class WearRecordResponse {
    private Long wearRecordId;
    private Long recommendationId;
    private LocalDate wornDate;
    private PreferenceChoice feedbackPreference;
    private String feedbackMemo;
    private BigDecimal feelsLike;
    private InnerLevel innerTopLevel;
    private InnerLevel innerBottomLevel;

    private List<WearRecordClothesItem> clothes = new ArrayList<>();
}
