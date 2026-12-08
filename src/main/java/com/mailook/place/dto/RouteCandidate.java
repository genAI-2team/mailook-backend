package com.mailook.place.dto;

import java.time.LocalTime;
import java.util.List;

import com.mailook.global.enums.DayOfWeek;

import lombok.AllArgsConstructor;
import lombok.Getter;

// '오늘 동선 바꾸기'에 보여줄 활동 장소 한 곳.
// 등록한 활동 장소는 모두 후보다. scheduled는 그날 원래 가는 요일인지이며, 창을 열 때 체크해 둘 장소다.
@Getter
@AllArgsConstructor
public class RouteCandidate {
    private Long placeId;
    private String name;
    private String address;
    private LocalTime arriveTime;
    private LocalTime leaveTime;
    private List<DayOfWeek> days;   // 원래 가는 요일
    private boolean scheduled;      // 그날이 원래 가는 요일이면 true
}
