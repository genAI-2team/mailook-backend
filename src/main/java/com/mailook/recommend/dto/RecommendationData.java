package com.mailook.recommend.dto;

import java.util.List;
import java.util.Map;

import com.mailook.ai.recommend.dto.TemperatureChoicePrompt;
import com.mailook.closet.entity.Clothes;
import com.mailook.closet.enums.ClothesCategory;
import com.mailook.closet.enums.OccasionTag;
import com.mailook.feedback.entity.Feedback;
import com.mailook.place.entity.TodayRoute;
import com.mailook.preference.entity.Preference;
import com.mailook.preference.entity.PreferenceHistory;
import com.mailook.preference.entity.PreferenceTrait;
import com.mailook.recommend.enums.TemperatureChoice;
import com.mailook.user.entity.UserSetting;
import com.mailook.warmth.dto.WarmthResult;
import com.mailook.weather.dto.OutdoorMoment;
import com.mailook.weather.entity.WeatherSnapshot;

import lombok.AllArgsConstructor;
import lombok.Getter;

/** 규칙 처리와 향후 LLM 전달에 사용할 데이터. 시점별 계절 그룹을 포함한다. */
@Getter
@AllArgsConstructor
public class RecommendationData {
    private final TodayRoute route;
    private final WeatherSnapshot weather;
    private final List<OutdoorMoment> moments;
    private final UserSetting userSetting;
    private final boolean unwell;
    private final WarmthResult warmth;
    private final boolean largeTempRange;
    private final Preference preference;
    private final List<PreferenceTrait> activePreferenceStatements;
    private final List<PreferenceTrait> allPreferenceStatements;
    private final List<PreferenceHistory> preferenceHistories;
    private final Map<ClothesCategory, List<Clothes>> clothesByCategory;
    private final Map<Long, List<OccasionTag>> clothesOccasionTags;
    private final List<MomentSeason> momentSeasons;
    private final List<MomentWeatherFactors> momentWeatherFactors;
    private final TemperatureSelection temperatureSelection;
    private final List<LayeringPair> layeringPairs;
    private final Map<Long, String> storageLocationNames;
    private final List<Feedback> recentFeedbacks;
    private final TemperatureChoicePrompt temperatureChoicePrompt;
    private final TemperatureChoice temperatureChoice;

    public RecommendationData withLayeringPairs(List<LayeringPair> pairs) {
        return new RecommendationData(route, weather, moments, userSetting, unwell, warmth,
                largeTempRange, preference, activePreferenceStatements, allPreferenceStatements,
                preferenceHistories, clothesByCategory, clothesOccasionTags, momentSeasons,
                momentWeatherFactors, temperatureSelection, List.copyOf(pairs),
                storageLocationNames, recentFeedbacks, temperatureChoicePrompt, temperatureChoice);
    }
}
