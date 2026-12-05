package com.mailook.preference.dto;

import java.util.ArrayList;
import java.util.List;
import lombok.Data;
import lombok.NoArgsConstructor;

// 이번 요약에서 도구가 기록하는 상태. DB 트랜잭션과 분리되어 있다.
@Data
@NoArgsConstructor
public class SummaryState {
    private Long userId;
    private List<SummaryItem> items = new ArrayList<>();
    private List<SummaryChoice> choices = new ArrayList<>();
    private List<SummaryFeedback> feedbacks = new ArrayList<>();
    private List<SummaryTrait> traits = new ArrayList<>();
    private List<SummaryTraitDraft> newTraits = new ArrayList<>();
    private List<SummaryTraitDraft> traitUpdates = new ArrayList<>();
}
