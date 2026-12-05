package com.mailook.preference.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;
import lombok.NoArgsConstructor;

// LLM에 넘기는 성향 문장. LLM에 넘기기 위해 DTO로 구성
@Data
@NoArgsConstructor
public class SummaryTrait {
    @JsonProperty("traitId")
    private Long preferenceTraitId;
    private String content;
    private int evidenceCount;
    private boolean rejected;
}
