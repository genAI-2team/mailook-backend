package com.mailook.recommend.dto;

import java.math.BigDecimal;

import com.mailook.closet.enums.ClothesCategory;

import lombok.AllArgsConstructor;
import lombok.Getter;

// 옷 추천에서 입기로 확정한 옷(WEAR 전체). 아이템 추천이 같은 옷·묶음을 다시 권하지 않게 쓴다.
@Getter
@AllArgsConstructor
public class SelectedClothes {
    private final Long clothesId;
    private final Long sameGroupId;
    private final ClothesCategory category;
    // [2026-12-11] 세부 종류(머플러·장갑 등). 같은 종류의 다른 물건을 또 권하지 않게 쓴다.
    private final String subType;
    private final BigDecimal clo;
}
