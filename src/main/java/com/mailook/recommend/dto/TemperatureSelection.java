package com.mailook.recommend.dto;

import java.util.List;

import com.mailook.weather.dto.OutdoorMoment;

import lombok.AllArgsConstructor;
import lombok.Getter;

// 추천 기준이 정해지면 전체 동선에서 선택한 시점 하나를 담는다.
// 20도 미만과 이상인 시점이 함께 있으면, 가장 추운 시점과 가장 더운 시점을 LLM 후보로 담는다.
@Getter
@AllArgsConstructor
public class TemperatureSelection {
    private final List<OutdoorMoment> candidates;
    private final boolean requiresLlmChoice;
}
