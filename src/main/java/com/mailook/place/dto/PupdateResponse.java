package com.mailook.place.dto;

import com.mailook.global.enums.DayOfWeek;
import com.mailook.place.entity.Pupdate;
import com.mailook.place.enums.IndoorTemp;
import com.mailook.place.enums.PlaceEnvironment;
import com.mailook.place.enums.PlaceType;
import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.List;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;

/** 장소·일정 설정 로직 — 2026-11-30 15:11 KST. 6. 목록과 수정 양식에 필요한 데이터만 응답한다. */
@Getter
@Slf4j
public class PupdateResponse {
    private final Long placeId;
    private final Long userId;
    private final PlaceType placeType;
    private final String name;
    private final String address;
    private final BigDecimal latitude;
    private final BigDecimal longitude;
    private final LocalTime departTime;
    private final LocalTime arriveTime;
    private final LocalTime leaveTime;
    private final PlaceEnvironment environment;
    private final IndoorTemp indoorTemp;
    private final List<DayOfWeek> days;

    public PupdateResponse(Pupdate place) {
        placeId = place.getPlaceId();
        userId = place.getUserId();
        placeType = place.getPlaceType();
        name = place.getName();
        address = place.getAddress();
        latitude = place.getLatitude();
        longitude = place.getLongitude();
        departTime = place.getDepartTime();
        arriveTime = place.getArriveTime();
        leaveTime = place.getLeaveTime();
        environment = place.getEnvironment();
        indoorTemp = place.getIndoorTemp();
        days = place.getDays();
    }
}
