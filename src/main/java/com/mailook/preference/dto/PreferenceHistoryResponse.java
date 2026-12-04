package com.mailook.preference.dto;

import java.time.LocalDateTime;
import com.mailook.preference.enums.ChangedBy;
import lombok.Data;
import lombok.NoArgsConstructor;

// 성향 값이 바뀌었을 때 이력 기록.
@Data
@NoArgsConstructor
public class PreferenceHistoryResponse {
    private Long preferenceHistoryId;
    private String field;
    private String beforeValue;
    private String afterValue;
    private ChangedBy changedBy;
    private String reason;
    private LocalDateTime createdAt;
}
