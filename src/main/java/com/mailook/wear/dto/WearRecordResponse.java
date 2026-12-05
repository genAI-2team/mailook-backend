package com.mailook.wear.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import com.mailook.feedback.enums.BodyPart;
import com.mailook.feedback.enums.DayContext;
import com.mailook.feedback.enums.PreferenceChoice;
import com.mailook.feedback.enums.Sensation;
import com.mailook.wear.enums.InnerLevel;

import lombok.Data;

/** 착용 기록 목록에서 하루치 옷, 피드백, 관측 정보를 담는다. */
@Data
public class WearRecordResponse {
    // 착용 기록의 기본 정보. 기록 ID, 연결된 추천 ID, 착용 날짜를 담는다.
    private Long wearRecordId;
    private Long recommendationId;
    private LocalDate wornDate;

    // 실제 착용한 옷 목록과 내의 상·하의 단계.
    private List<WearRecordClothesItem> clothes = new ArrayList<>();
    private InnerLevel innerTopLevel;
    private InnerLevel innerBottomLevel;

    // 날씨 정보.
    private BigDecimal feelsLike;

    // 피드백의 선택값과 메모.
    private PreferenceChoice feedbackPreference;
    private String feedbackMemo;

    // 피드백에서 선택한 체감, 신체 부위, 그날 상황.
    private Sensation feedbackSensation;
    private List<BodyPart> feedbackBodyParts = new ArrayList<>();
    private List<DayContext> feedbackDayContexts = new ArrayList<>();

    // 연결된 추천에 저장된 당시 컨디션. 추천이 없으면 null.
    private Boolean unwell;

}
