package com.mailook.wear.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import com.mailook.closet.enums.OccasionTag;
import com.mailook.feedback.enums.PreferenceChoice;
import com.mailook.wear.enums.InnerLevel;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

// 착용 기록 기간 조회 한 건. 응답으로 나가지 않고, 컨트롤러가 응답으로 옮긴다.
@Getter
@Setter
@NoArgsConstructor
public class WearRecordHistory {
    private Long wearRecordId;
    private Long recommendationId;
    private LocalDate wornDate;
    private PreferenceChoice feedbackPreference;
    private String feedbackMemo;
    private BigDecimal feelsLike;
    private InnerLevel innerTopLevel;
    private InnerLevel innerBottomLevel;
    private List<WornClothes> clothes = new ArrayList<>();

    // 그 기록에 붙은 옷 한 벌.
    @Getter
    @Setter
    @NoArgsConstructor
    public static class WornClothes {
        private Long clothesId;
        private String name;
        private List<OccasionTag> tags = new ArrayList<>();
    }
}
