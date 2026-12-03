package com.mailook.wear.dto;

import java.util.List;

import com.mailook.global.enums.Situation;
import com.mailook.wear.enums.InnerLevel;

import lombok.Data;

/** 착용 기록 등록 요청에 담기는 추천 ID, 옷 목록, 오늘 상황이다. */
@Data
public class WearRecordRequest {
    private Long recommendationId;
    // 직접 선택하거나 추천 조합에서 교체한 뒤 실제로 입을 옷의 ID다.
    private List<Long> clothesIds;
    private Situation situation;
    // 없으면 NONE. 등록은 아직 하지 않는다.
    private InnerLevel innerTopLevel;
    private InnerLevel innerBottomLevel;
}
