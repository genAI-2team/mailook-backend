package com.mailook.preference.dto;

import java.util.ArrayList;
import java.util.List;
import lombok.Data;
import lombok.NoArgsConstructor;

// 모델이 고른 후보. 저장 전에 state에만 둔다.
@Data
@NoArgsConstructor
public class SummaryChoice {
    private String itemId;
    private String optionId;
    private String reason;
    private List<Long> evidenceFeedbackIds = new ArrayList<>();
}
