package com.mailook.weather.dto;

import java.time.LocalDateTime;
import com.mailook.global.enums.WeatherMoment;
import lombok.Data;
import lombok.NoArgsConstructor;

// 그날 바깥 시점 하나. 보온 계산에 넘기는 값과, 피드백이 예보를 다시 찾을 위치만 담는다.
@Data
@NoArgsConstructor
public class OutdoorMoment {
    private int seq; // 그날 바깥 시점 순서(1부터)
    private double feelsLike; // 그 시점 체감온도(°)
    private WeatherMoment moment;
    private Long placeId;
    private Integer nx;
    private Integer ny;
    private LocalDateTime forecastAt;

    public OutdoorMoment(int seq, double feelsLike) {
        this.seq = seq;
        this.feelsLike = feelsLike;
    }
}
