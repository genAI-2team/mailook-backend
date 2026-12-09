package com.mailook.ai.recommend.dto;

import java.time.LocalTime;

import com.mailook.place.enums.PlaceEnvironment;

import lombok.AllArgsConstructor;
import lombok.Getter;

// 온도 판단 입력으로 JSON 직렬화된다.
@Getter
@AllArgsConstructor
public class PlaceStay {
    private final Long placeId;
    private final String name;
    private final LocalTime arriveTime;
    private final LocalTime leaveTime;
    private final PlaceEnvironment environment;
    private final Long stayMinutes;
}
