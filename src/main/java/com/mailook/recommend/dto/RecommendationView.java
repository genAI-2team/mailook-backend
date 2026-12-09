package com.mailook.recommend.dto;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import com.mailook.global.enums.Situation;
import com.mailook.recommend.entity.RecommendationWeather;
import com.mailook.wear.enums.InnerLevel;

import lombok.AllArgsConstructor;
import lombok.Getter;

// 오늘 추천·새로 추천받기·다른 조합 보기 응답.
// 날씨는 저장 당시 스냅샷 ID를 유지한다. 조회 요청에서 새 예보를 가져와 덮어쓰지 않는다.
@Getter
@AllArgsConstructor
public class RecommendationView {
    private final Long recommendationId;
    private final LocalDate recommendDate;
    private final Situation situation;
    private final boolean unwell;
    // 안에 입을 내의 단계(NONE이면 안내하지 않음). 화면의 "안에 입기" 카드에 쓴다
    private final InnerLevel innerTopLevel;
    private final InnerLevel innerBottomLevel;
    private final String reason;
    private final LocalDateTime createdAt;
    private final List<RecommendedItem> items;
    private final List<RecommendationWeather> weathers;
}
