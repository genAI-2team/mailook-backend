package com.mailook.weather.service;

import java.time.LocalDateTime;
import java.util.List;
import com.mailook.weather.dto.WeatherReading;
import com.mailook.weather.enums.WeatherKind;

// 한 격자·한 발표의 시간대를 한 번에 가져온다. 기상청과 모의가 같은 모양이다.
public interface WeatherClient {

    // 각 값의 forecastAt이 그 시간대다.
    List<WeatherReading> readAll(int nx, int ny, LocalDateTime baseAt, WeatherKind kind);
}
