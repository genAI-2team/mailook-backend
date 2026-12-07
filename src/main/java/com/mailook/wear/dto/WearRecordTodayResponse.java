package com.mailook.wear.dto;

import java.time.LocalDate;
import java.util.List;

import com.mailook.global.enums.Situation;
import com.mailook.wear.enums.InnerLevel;

import lombok.AllArgsConstructor;
import lombok.Getter;

// 오늘 착용 기록. recommendationId가 null이면 직접 고른 기록이고, feedbackDone이 true면 잠겨서 바꿀 수 없다.
@Getter
@AllArgsConstructor
public class WearRecordTodayResponse {
    private Long wearRecordId;
    private LocalDate wornDate;
    private Long recommendationId;
    private Situation situation;
    private InnerLevel innerTopLevel;
    private InnerLevel innerBottomLevel;
    private List<WearRecordTodayClothes> clothes;
    private boolean feedbackDone;
}
