package com.mailook.feedback.dto;

import java.time.LocalDateTime;
import com.mailook.global.enums.WeatherMoment;
import lombok.Data;
import lombok.NoArgsConstructor;

// 피드백을 붙일 착용 기록과, 그날 추천의 기준 시점.
// 추천이 없거나 기준 시점이 없으면 moment 이하가 비어 있다.
@Data
@NoArgsConstructor
public class FeedbackWearContext {
    private Long wearRecordId;
    private Long recommendationId;
    private WeatherMoment moment;
    private Long placeId;
    private Long forecastSnapshotId;
    private Integer nx;
    private Integer ny;
    private LocalDateTime forecastAt;
    private boolean unwell;
}
