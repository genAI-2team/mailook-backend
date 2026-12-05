package com.mailook.preference.dto;

import java.time.LocalDateTime;
import java.util.List;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.mailook.feedback.enums.BodyPart;
import com.mailook.feedback.enums.DayContext;
import com.mailook.feedback.enums.PreferenceChoice;
import com.mailook.feedback.enums.Sensation;
import com.mailook.feedback.enums.WeatherFactor;
import lombok.Data;
import lombok.NoArgsConstructor;

// LLM에 넘기는 피드백 한 건. 테이블 한 줄이 아니다.
@Data
@NoArgsConstructor
public class SummaryFeedback {
    private Long feedbackId;
    private PreferenceChoice preference;
    private Sensation sensation;
    private LocalDateTime createdAt;
    private Double feelsLike;
    private List<BodyPart> bodyParts;
    private List<WeatherFactor> weatherFactors;
    private List<DayContext> dayContexts;
    private String memo;
    // summarized_at 이후에 저장된 피드백이면 true.
    @JsonProperty("isNew")
    private boolean isNew;
}
