package com.mailook.recommend.dto;

import java.util.List;
import java.util.Map;

import com.mailook.global.enums.Situation;
import com.mailook.place.entity.TodayRoute;
import com.mailook.weather.dto.OutdoorMoment;
import com.mailook.weather.entity.WeatherSnapshot;

import lombok.AllArgsConstructor;
import lombok.Getter;

// 아이템 추천 LLM 입력의 맥락. JSON으로 직렬화된다.
@Getter
@AllArgsConstructor
public class BringItemData {
    private final TodayRoute route;
    private final List<OutdoorMoment> moments;
    private final Map<Integer, WeatherSnapshot> snapshots;
    private final List<MomentSeason> seasons;
    private final Situation situation;
    private final List<SelectedClothes> selectedTopsAndOuters;
}
