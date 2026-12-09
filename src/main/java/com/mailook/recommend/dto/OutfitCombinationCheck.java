package com.mailook.recommend.dto;

import java.util.List;

import com.mailook.closet.enums.ClothesCategory;

import lombok.AllArgsConstructor;
import lombok.Getter;

// duplicateCategories는 허용 여부와 관계없이 조합 안에서 중복된 카테고리다.
@Getter
@AllArgsConstructor
public class OutfitCombinationCheck {
    private final List<ClothesCategory> duplicateCategories;
    private final boolean hasRepeatedClothes;
    private final boolean canCombine;
}
