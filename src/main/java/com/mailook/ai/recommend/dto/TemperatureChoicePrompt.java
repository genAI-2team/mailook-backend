package com.mailook.ai.recommend.dto;

import java.util.List;

import com.mailook.feedback.entity.Feedback;
import com.mailook.preference.entity.Preference;
import com.mailook.preference.entity.PreferenceTrait;
import com.mailook.user.entity.UserSetting;
import com.mailook.weather.dto.OutdoorMoment;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public class TemperatureChoicePrompt {
    private final List<OutdoorMoment> moments;
    private final List<PlaceStay> stays;
    private final boolean largeTempRange;
    private final List<Feedback> recentFeedbacks;
    private final UserSetting userSetting;
    private final Preference preference;
    private final List<PreferenceTrait> activePreferenceStatements;
}
