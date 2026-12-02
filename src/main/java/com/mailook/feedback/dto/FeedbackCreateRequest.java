package com.mailook.feedback.dto;

import java.util.List;
import com.mailook.feedback.enums.BodyPart;
import com.mailook.feedback.enums.DayContext;
import com.mailook.feedback.enums.PreferenceChoice;
import com.mailook.feedback.enums.Sensation;
import com.mailook.feedback.enums.WeatherFactor;
import lombok.Data;
import lombok.NoArgsConstructor;

// 피드백 저장. preference만 필수다. 나머지 선택 목록이 비어 있으면 그 테이블은 쓰지 않는다.
@Data
@NoArgsConstructor
public class FeedbackCreateRequest {
    private Long wearRecordId;
    private PreferenceChoice preference;
    private Sensation sensation;
    private List<BodyPart> bodyParts;
    private List<WeatherFactor> weatherFactors;
    private List<DayContext> dayContexts;
    private String memo;
}
