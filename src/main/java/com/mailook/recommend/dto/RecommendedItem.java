package com.mailook.recommend.dto;

import java.math.BigDecimal;

import com.mailook.closet.enums.ClothesCategory;
import com.mailook.closet.enums.SeasonUse;
import com.mailook.recommend.enums.ItemRole;

import lombok.AllArgsConstructor;
import lombok.Getter;

// 추천 응답의 옷 한 줄. 바꾸기 후보 목록도 같은 모양이다. 보관 위치가 없으면 "지정 없음"이다.
// clo는 화면이 따뜻한 정도 막대로 바꾸고, seasonUse는 액세서리·양말·신발의 계절 용도 태그에 쓴다(나머지는 null).
@Getter
@AllArgsConstructor
public class RecommendedItem {
    private final Long clothesId;
    private final String name;
    private final ClothesCategory category;
    private final BigDecimal clo;
    private final SeasonUse seasonUse;
    private final String imageUrl;
    private final ItemRole role;
    private final String reason;
    private final Long storageLocationId;
    private final String storageLocationName;
}
