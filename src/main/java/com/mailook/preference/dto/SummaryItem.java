package com.mailook.preference.dto;

import java.util.ArrayList;
import java.util.List;
import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Data;
import lombok.NoArgsConstructor;

// 이번 요약에서 고를 수 있는 항목. 후보 밖의 값은 없다.
@Data
@NoArgsConstructor
public class SummaryItem {
    private String itemId;
    private String field;
    private int current;
    private List<SummaryCandidate> options = new ArrayList<>();
    private String codeSuggestion;
    private String codeReason;
    private List<Long> evidence = new ArrayList<>();
    // 사용자가 직접 고친 값이면 true. 프롬프트 JSON에 넣는다.
    private boolean locked;
    // 로그용. 프롬프트 JSON에는 넣지 않는다.
    @JsonIgnore
    private int overlapCount;
    // 최근 보정 중 0보다 큰 건수. 프롬프트에는 넣지 않는다.
    @JsonIgnore
    private int warmerCount;
    // 최근 보정 중 0보다 작은 건수. 프롬프트에는 넣지 않는다.
    @JsonIgnore
    private int lighterCount;
}
