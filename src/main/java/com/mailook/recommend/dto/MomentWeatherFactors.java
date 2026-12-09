package com.mailook.recommend.dto;

import lombok.AllArgsConstructor;
import lombok.Getter;

// 출발지·목적지 계절 그룹에 따라 추천에 고려할 날씨 요소(풍속/습도와 햇빛)을 저장한다.
// 가을과 겨울에는 추천을 할 때 풍속만 고려한다./여름과 봄에는 습도와 햇빛만 고려한다.
@Getter
@AllArgsConstructor
public class MomentWeatherFactors {
    private final int seq;
    private final boolean considerWind;
    private final boolean considerHumidity;
    private final boolean considerSunlight;
}
