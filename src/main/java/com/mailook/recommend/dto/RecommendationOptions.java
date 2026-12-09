package com.mailook.recommend.dto;

import java.util.List;

import com.mailook.global.enums.Situation;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

// 새로 추천받기 요청 본문. 생략한 값은 저장된 설정과 오늘 동선으로 채운다.
// todayPlaceIds로 오늘 동선의 활동 장소들을 선택한다. 생략하거나 비우면 원래 동선을 모두 사용한다.
@Data
@NoArgsConstructor
@AllArgsConstructor
public class RecommendationOptions {
    private Situation situation;
    private Boolean unwell;
    private List<Long> todayPlaceIds;
}
