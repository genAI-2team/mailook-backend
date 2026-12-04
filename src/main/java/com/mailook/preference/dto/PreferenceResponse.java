package com.mailook.preference.dto;

import java.time.LocalDateTime;
import lombok.Data;
import lombok.NoArgsConstructor;

// 내 성향 조회. 추위·더위 보정, 민감도, 잠금, 근거 건수.
@Data
@NoArgsConstructor
public class PreferenceResponse {
    private int coldOffset;
    private int heatOffset;
    private int windSensitivity;
    private int humidSensitivity;
    private int sunSensitivity;
    private boolean coldOffsetLocked;
    private boolean heatOffsetLocked;
    private boolean windLocked;
    private boolean humidLocked;
    private boolean sunLocked;
    private int feedbackCount;
    private LocalDateTime summarizedAt;
    // 컬럼이 아니다. 이 서버에서 요약을 도는 중이면 true.
    private boolean summarizing;
}
