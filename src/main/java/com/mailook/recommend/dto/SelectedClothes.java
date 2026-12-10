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
    private final BigDecimal clo;
}
