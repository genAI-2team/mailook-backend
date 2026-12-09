package com.mailook.recommend.dto;

import java.util.List;

import com.mailook.wear.enums.InnerLevel;

import lombok.Data;

// "이걸로 입을게요" 요청. clothesIds를 비우면 추천의 입는 옷(WEAR)을 그대로 기록한다.
// 바꾸기로 자리를 바꾼 조합이면 실제로 입을 옷 ID를 보낸다. 내의 단계는 없으면 NONE이다.
@Data
public class RecommendationWearRequest {
    private List<Long> clothesIds;
    private InnerLevel innerTopLevel;
    private InnerLevel innerBottomLevel;
}
