package com.mailook.weather.enums;

// 홈 날씨 요약에 붙는 그날 날씨 특징. 기준은 OutdoorMomentService.summarize에 있다.
public enum WeatherCondition {
    // 오늘 밖에 있는 시점들의 기온 차가 10° 이상
    BIG_TEMPERATURE_RANGE,
    // 풍속 9m/s 이상 14m/s 미만(기상청 "강한 바람")
    STRONG_WIND,
    // 풍속 14m/s 이상(기상청 강풍주의보 기준)
    GALE
}
