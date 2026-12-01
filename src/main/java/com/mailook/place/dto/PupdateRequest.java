package com.mailook.place.dto;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;
import com.mailook.global.enums.DayOfWeek;
import com.mailook.place.enums.IndoorTemp;
import com.mailook.place.enums.PlaceEnvironment;
import com.mailook.place.enums.PlaceType;
import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.List;
import lombok.Getter;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;

/** 장소·일정 설정 로직 — 2026-11-30 15:11 KST. 1. 화면의 snake_case JSON 입력을 받는다.
 * 사용자 ID는 입력받지 않고 Controller에서 검증한 JWT를 사용한다.
 */
@Getter
@Setter
@Slf4j
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public class PupdateRequest {
    private PlaceType placeType;
    private String name;
    private String address;
    private BigDecimal latitude;
    private BigDecimal longitude;
    private LocalTime departTime;
    private LocalTime arriveTime;
    private LocalTime leaveTime;
    private PlaceEnvironment environment;
    private IndoorTemp indoorTemp;
    private List<Schedule> schedules;

    @Getter
    @Setter
    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public static class Schedule {
        private DayOfWeek dayOfWeek;
    }
}
