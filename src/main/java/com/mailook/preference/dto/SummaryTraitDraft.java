package com.mailook.preference.dto;

import java.util.ArrayList;
import java.util.List;
import lombok.Data;
import lombok.NoArgsConstructor;

// 도구가 검사한 뒤 모아 두는 문장. 저장 전에는 DB에 쓰지 않는다.
@Data
@NoArgsConstructor
public class SummaryTraitDraft {
    private Long traitId;
    private String content;
    private List<Long> evidenceIds = new ArrayList<>();
}
