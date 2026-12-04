package com.mailook.preference.dto;

import lombok.Data;
import lombok.NoArgsConstructor;

// AI가 정리한 성향 문장.
@Data
@NoArgsConstructor
public class PreferenceTraitResponse {
    private Long preferenceTraitId;
    private String content;
    private int evidenceCount;
    private boolean rejected;
}
