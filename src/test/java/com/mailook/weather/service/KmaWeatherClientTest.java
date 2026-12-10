package com.mailook.weather.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mailook.weather.dto.WeatherReading;

// 기상청 응답 항목을 WeatherReading으로 바꾸는 부분만 검사한다. 네트워크는 부르지 않는다.
class KmaWeatherClientTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    private List<JsonNode> items(String json) throws Exception {
        List<JsonNode> items = new ArrayList<>();
        objectMapper.readTree(json).forEach(items::add);
        return items;
    }

    // 같은 시각의 항목을 한 줄로 묶고, 기온이 없는 시각은 뺀다
    @Test
    void forecast_groupsByTime() throws Exception {
        List<WeatherReading> readings = KmaWeatherClient.parseForecast(items("""
                [
                  {"category":"TMP","fcstDate":"20261210","fcstTime":"0900","fcstValue":"-3"},
                  {"category":"WSD","fcstDate":"20261210","fcstTime":"0900","fcstValue":"4.2"},
                  {"category":"REH","fcstDate":"20261210","fcstTime":"0900","fcstValue":"55"},
                  {"category":"PTY","fcstDate":"20261210","fcstTime":"0900","fcstValue":"0"},
                  {"category":"SKY","fcstDate":"20261210","fcstTime":"0900","fcstValue":"1"},
                  {"category":"POP","fcstDate":"20261210","fcstTime":"1000","fcstValue":"20"}
                ]
                """));

        assertEquals(1, readings.size());
        WeatherReading reading = readings.getFirst();
        assertEquals(LocalDateTime.of(2026, 12, 10, 9, 0), reading.getForecastAt());
        assertEquals(-3, reading.getTemperature(), 1e-9);
        assertEquals(4.2, reading.getWindSpeed(), 1e-9);
        assertEquals(55, reading.getHumidity());
        assertEquals("0", reading.getPrecipitationType());
        assertEquals("1", reading.getSky());
    }

    // 실황은 T1H를 기온으로 쓰고, 결측(+900 이상)인 풍속은 0으로 둔다. 하늘 상태는 없다
    @Test
    void observed_usesT1hAndSkipsMissing() throws Exception {
        LocalDateTime at = LocalDateTime.of(2026, 12, 10, 8, 0);
        WeatherReading reading = KmaWeatherClient.parseObserved(items("""
                [
                  {"category":"T1H","obsrValue":"-1.5"},
                  {"category":"WSD","obsrValue":"999"},
                  {"category":"REH","obsrValue":"61"},
                  {"category":"PTY","obsrValue":"3"}
                ]
                """), at);

        assertEquals(-1.5, reading.getTemperature(), 1e-9);
        assertEquals(0, reading.getWindSpeed(), 1e-9);
        assertEquals(61, reading.getHumidity());
        assertEquals("3", reading.getPrecipitationType());
        assertNull(reading.getSky());
        assertEquals(at, reading.getForecastAt());
    }

    // 기온이 없으면 실황 한 줄을 만들지 않는다
    @Test
    void observed_withoutTemperatureIsNull() throws Exception {
        assertNull(KmaWeatherClient.parseObserved(items("[{\"category\":\"REH\",\"obsrValue\":\"50\"}]"),
                LocalDateTime.of(2026, 12, 10, 8, 0)));
    }
}
