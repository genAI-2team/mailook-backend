package com.mailook.weather.dto;

import lombok.Data;
import lombok.NoArgsConstructor;

// 화면의 바깥 시점 예보 한 줄. 저장되는 기준 시점과는 별개다.
@Data
@NoArgsConstructor
public class MomentWeatherResponse {
    private int seq;
    private String moment;
    private String time;
    private Long placeId;
    private String placeName;
    private double feelsLike;
    private double temperature;
    private double windSpeed;
    private int humidity;
    private String sky;
    private String precipitationType;
    private boolean deciding;
}
