package com.mailook.recommend.dto;

import java.time.LocalDateTime;
import java.util.List;

import lombok.Data;
import lombok.NoArgsConstructor;

// 추천 재료 확인용 디버그 요청(POST /api/recommendations/debug).
@Data
@NoArgsConstructor
public class RecommendationDebugRequest {
    private int nx;
    private int ny;
    private LocalDateTime forecastAt;
    private List<Double> outfitClos;
    private List<Double> innerClos;
    private List<Double> indoorTemps;
    private double coldOffset;
    private double heatOffset;
    private boolean unwell;
}
