package com.mailook.ai.recommend.dto;

import java.util.List;

import com.mailook.recommend.dto.LayeringPair;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

// LLM 응답을 역직렬화하므로 기본 생성자와 setter를 둔다.
@Data
@NoArgsConstructor
@AllArgsConstructor
public class OutfitSelection {
    private List<Long> wearClothesIds;
    private List<Long> bringClothesIds;
    private List<LayeringPair> layeringPairs;
}
