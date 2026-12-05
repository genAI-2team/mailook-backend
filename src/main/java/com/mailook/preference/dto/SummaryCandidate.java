package com.mailook.preference.dto;

import lombok.Data;
import lombok.NoArgsConstructor;

// 항목의 후보 하나. optionId가 keep이면 현재 값이다.
@Data
@NoArgsConstructor
public class SummaryCandidate {
    private String optionId;
    private int after;
}
