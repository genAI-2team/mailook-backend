package com.mailook.ai.recommend.dto;

import java.util.ArrayList;
import java.util.List;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class OutfitExplanation {
    private String reason;
    // [2026-12-11] 조합의 BRING마다 챙기면 좋은 이유. 설명을 받지 못하면 빈 목록이다.
    private List<BringReason> bringReasons = new ArrayList<>();
}
