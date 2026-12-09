package com.mailook.recommend.dto;

import java.util.List;

import com.mailook.ai.recommend.dto.ItemRecommendation;

import lombok.AllArgsConstructor;
import lombok.Getter;

// 사용자가 선택해서 챙길 제안 목록. 확정 후 기존 추천에 BRING으로 추가 저장한다.
@Getter
@AllArgsConstructor
public class SuggestedItems {
    private final List<ItemRecommendation> suggestedItems;
    private final String message;

    public SuggestedItems(List<ItemRecommendation> suggestedItems) {
        this(suggestedItems, suggestedItems.isEmpty() ? "추천할 수 있는 아이템이 없습니다." : null);
    }
}
