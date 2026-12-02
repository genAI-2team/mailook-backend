package com.mailook.feedback.dto;

import java.time.LocalDateTime;
import java.util.List;
import com.mailook.feedback.enums.PreferenceChoice;
import lombok.Data;
import lombok.NoArgsConstructor;

// 보정 계산에 쓰는 지난 피드백. 체감과 입은 옷 clo만 담는다.
@Data
@NoArgsConstructor
public class FeedbackSample {
    private Long feedbackId;
    private PreferenceChoice preference;
    private Long wearRecordId;
    private double feelsLike;
    private boolean unwell;
    private LocalDateTime createdAt;
    private List<Double> clos;
}
