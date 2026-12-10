package com.mailook.weather.dto;

import java.util.ArrayList;
import java.util.List;
import lombok.Data;
import lombok.NoArgsConstructor;

// 홈 날씨용. 집 출발 날씨(home)와, 활동 장소에서 오늘 가장 추운 때(추운 날) 또는 가장 더운 때(더운 날)(peak).
// season: 그날 체감이 한 번이라도 20° 미만이면 COLD, 아니면 HOT. 이동 시점 고르는 기준과 같다.
// 활동 장소가 없는 날은 home이 집의 낮(12~18시) 날씨이고 peak는 null이다. 동선이 없으면 둘 다 null.
// conditions: 그날 날씨 특징(WeatherCondition 이름). 일교차 큼, 강한 바람, 강풍. 없으면 빈 목록.
@Data
@NoArgsConstructor
public class WeatherSummaryResponse {
    private String season;
    private MomentWeatherResponse home;
    private MomentWeatherResponse peak;
    private List<String> conditions = new ArrayList<>();
}
