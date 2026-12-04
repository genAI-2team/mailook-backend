package com.mailook.preference.dto;

import java.util.List;
import lombok.Data;
import lombok.NoArgsConstructor;

// 내 성향 직접 수정. null인 항목은 보내지 않은 값이라 그대로 둔다.
// traits가 null이거나 비어 있으면 문장은 건드리지 않는다.
@Data
@NoArgsConstructor
public class PreferenceUpdateRequest {
    private Integer coldOffset;
    private Integer heatOffset;
    private Integer windSensitivity;
    private Integer humidSensitivity;
    private Integer sunSensitivity;
    private List<TraitChange> traits;

    // 성향 문장의 거절 여부만 바꾼다.
    @Data
    @NoArgsConstructor
    public static class TraitChange {
        private Long preferenceTraitId;
        private Boolean rejected;
    }
}
