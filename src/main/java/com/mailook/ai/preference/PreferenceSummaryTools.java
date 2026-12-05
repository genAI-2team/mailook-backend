package com.mailook.ai.preference;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import com.mailook.preference.dto.SummaryCandidate;
import com.mailook.preference.dto.SummaryChoice;
import com.mailook.preference.dto.SummaryFeedback;
import com.mailook.preference.dto.SummaryItem;
import com.mailook.preference.dto.SummaryState;
import com.mailook.preference.dto.SummaryTrait;
import com.mailook.preference.dto.SummaryTraitDraft;
import com.mailook.preference.service.SummaryCandidates;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

// 후보 선택과 문장을 검사하고 state에만 기록한다. DB에는 쓰지 않는다.
@Component
@Slf4j
public class PreferenceSummaryTools {

    // 기타 피드백 255자 제한(후에 수정 필요하면 수정)
    private static final int CONTENT_MAX = 255;

    @Tool(description = "항목의 후보 중 하나를 고른다. 후보 밖 값은 만들지 않는다. 애매하면 keep을 고른다.")
    public String chooseOption(
            @ToolParam(description = "항목 id") String itemId,
            @ToolParam(description = "후보 id") String optionId,
            @ToolParam(description = "판단 이유 한 문장") String reason,
            @ToolParam(description = "판단 근거 피드백 id. 코드 제안과 다르면 1개 이상") List<Long> evidenceFeedbackIds,
            ToolContext toolContext) {
        SummaryState state = state(toolContext);
        log.info("도구 호출 chooseOption userId={} itemId={} optionId={} reason={} evidence={}",
                state.getUserId(), itemId, optionId, reason, evidenceFeedbackIds);
        String result = chooseOption(itemId, optionId, reason, evidenceFeedbackIds, state);
        log.info("도구 반환 chooseOption userId={} itemId={} result={}", state.getUserId(), itemId, result);
        return result;
    }

    @Tool(description = "새 성향 문장을 만든다. 기존 문장과 같은 뜻이면 updateTrait를 사용한다.")
    public String saveTrait(
            @ToolParam(description = "성향 문장") String content,
            @ToolParam(description = "근거 피드백 id") List<Long> evidenceFeedbackIds,
            ToolContext toolContext) {
        SummaryState state = state(toolContext);
        log.info("도구 호출 saveTrait userId={} content={} evidence={}",
                state.getUserId(), content, evidenceFeedbackIds);
        String result = saveTrait(content, evidenceFeedbackIds, state);
        log.info("도구 반환 saveTrait userId={} result={}", state.getUserId(), result);
        return result;
    }

    @Tool(description = "기존 성향 문장에 새 피드백 근거를 더한다. 예전 피드백 id는 넣지 않는다.")
    public String updateTrait(
            @ToolParam(description = "성향 문장 id") Long traitId,
            @ToolParam(description = "고친 문장") String content,
            @ToolParam(description = "새로 더할 피드백 id. isNew가 true인 것만") List<Long> evidenceFeedbackIds,
            ToolContext toolContext) {
        SummaryState state = state(toolContext);
        log.info("도구 호출 updateTrait userId={} traitId={} content={} evidence={}",
                state.getUserId(), traitId, content, evidenceFeedbackIds);
        String result = updateTrait(traitId, content, evidenceFeedbackIds, state);
        log.info("도구 반환 updateTrait userId={} traitId={} result={}", state.getUserId(), traitId, result);
        return result;
    }

    public String chooseOption(String itemId, String optionId, String reason, List<Long> evidenceFeedbackIds, SummaryState state) {
        SummaryItem item = item(itemId, state);
        if (item == null) {
            return "이번 요약의 항목이 아닙니다.";
        }
        if (chosen(itemId, state)) {
            return "이미 고른 항목입니다.";
        }
        SummaryCandidate option = option(item, optionId);
        if (option == null) {
            return "이 항목의 후보가 아닙니다.";
        }
        List<Long> ids = distinct(evidenceFeedbackIds);
        if (item.getCodeSuggestion() == null || !item.getCodeSuggestion().equals(optionId)) {
            if (ids.isEmpty()) {
                return "제안과 다른 후보는 근거 피드백이 필요합니다.";
            }
            for (Long id : ids) {
                if (find(state, id) == null) {
                    return "이번 요약에 없는 피드백입니다.";
                }
            }
        }
        for (SummaryChoice earlier : state.getChoices()) {
            SummaryItem other = item(earlier.getItemId(), state);
            SummaryCandidate earlierOption = other == null ? null : option(other, earlier.getOptionId());
            if (earlierOption != null && SummaryCandidates.blocks(other, earlierOption.getAfter(), item, option.getAfter())) {
                return "근거가 겹치는 같은 방향 변경은 함께 고를 수 없습니다.";
            }
        }
        SummaryChoice choice = new SummaryChoice();
        choice.setItemId(itemId);
        choice.setOptionId(optionId);
        choice.setReason(reason);
        choice.setEvidenceFeedbackIds(ids);
        state.getChoices().add(choice);
        return "골랐습니다.";
    }

    public String saveTrait(String content, List<Long> evidenceFeedbackIds, SummaryState state) {
        String rejected = checkContent(content, state, true);
        if (rejected != null) {
            return rejected;
        }
        List<Long> ids = distinct(evidenceFeedbackIds);
        if (ids.isEmpty()) {
            return "근거 피드백이 없습니다.";
        }
        for (Long id : ids) {
            if (find(state, id) == null) {
                return "이번 요약에 없는 피드백입니다.";
            }
        }
        SummaryTraitDraft draft = new SummaryTraitDraft();
        draft.setContent(content);
        draft.setEvidenceIds(ids);
        state.getNewTraits().add(draft);
        return "문장을 기록했습니다.";
    }

    public String updateTrait(Long traitId, String content, List<Long> evidenceFeedbackIds, SummaryState state) {
        SummaryTrait existing = trait(traitId, state);
        if (existing == null) {
            return "이 사용자의 문장이 아닙니다.";
        }
        if (existing.isRejected()) {
            return "거절한 문장은 고칠 수 없습니다.";
        }
        if (traitUpdated(traitId, state)) {
            return "이미 고친 문장입니다.";
        }
        String rejected = checkContent(content, state, false);
        if (rejected != null) {
            return rejected;
        }
        List<Long> ids = distinct(evidenceFeedbackIds);
        if (ids.isEmpty()) {
            return "근거 피드백이 없습니다.";
        }
        for (Long id : ids) {
            SummaryFeedback feedback = find(state, id);
            if (feedback == null) {
                return "이번 요약에 없는 피드백입니다.";
            }
            if (!feedback.isNew()) {
                return "기존 문장에는 새 피드백만 근거로 더할 수 있음";
            }
        }
        SummaryTraitDraft draft = new SummaryTraitDraft();
        draft.setTraitId(traitId);
        draft.setContent(content);
        draft.setEvidenceIds(ids);
        state.getTraitUpdates().add(draft);
        return "문장 수정을 기록했습니다.";
    }

    private SummaryState state(ToolContext toolContext) {
        Object value = toolContext.getContext().get("state");
        if (value instanceof SummaryState found) {
            return found;
        }
        throw new IllegalStateException("요약 상태가 없습니다.");
    }

    private SummaryItem item(String itemId, SummaryState state) {
        if (itemId == null || state.getItems() == null) {
            return null;
        }
        for (SummaryItem item : state.getItems()) {
            if (itemId.equals(item.getItemId())) {
                return item;
            }
        }
        return null;
    }

    private boolean traitUpdated(Long traitId, SummaryState state) {
        if (traitId == null || state.getTraitUpdates() == null) {
            return false;
        }
        for (SummaryTraitDraft draft : state.getTraitUpdates()) {
            if (traitId.equals(draft.getTraitId())) {
                return true;
            }
        }
        return false;
    }

    private boolean chosen(String itemId, SummaryState state) {
        if (state.getChoices() == null) {
            return false;
        }
        for (SummaryChoice choice : state.getChoices()) {
            if (itemId.equals(choice.getItemId())) {
                return true;
            }
        }
        return false;
    }

    private SummaryCandidate option(SummaryItem item, String optionId) {
        if (optionId == null || item.getOptions() == null) {
            return null;
        }
        for (SummaryCandidate option : item.getOptions()) {
            if (optionId.equals(option.getOptionId())) {
                return option;
            }
        }
        return null;
    }

    private String checkContent(String content, SummaryState state, boolean rejectSameText) {
        if (content == null || content.isBlank()) {
            return "문장이 비어 있습니다.";
        }
        if (content.length() > CONTENT_MAX) {
            return "문장은 255자까지입니다.";
        }
        if (!rejectSameText) {
            return null;
        }
        if (state.getTraits() != null) {
            for (SummaryTrait trait : state.getTraits()) {
                if (content.equals(trait.getContent())) {
                    return "이미 있는 문장과 글자가 같습니다.";
                }
            }
        }
        for (SummaryTraitDraft draft : state.getNewTraits()) {
            if (content.equals(draft.getContent())) {
                return "이미 있는 문장과 글자가 같습니다.";
            }
        }
        return null;
    }

    private SummaryTrait trait(Long traitId, SummaryState state) {
        if (traitId == null || state.getTraits() == null) {
            return null;
        }
        for (SummaryTrait trait : state.getTraits()) {
            if (traitId.equals(trait.getPreferenceTraitId())) {
                return trait;
            }
        }
        return null;
    }

    private SummaryFeedback find(SummaryState state, Long feedbackId) {
        if (feedbackId == null || state.getFeedbacks() == null) {
            return null;
        }
        for (SummaryFeedback feedback : state.getFeedbacks()) {
            if (feedbackId.equals(feedback.getFeedbackId())) {
                return feedback;
            }
        }
        return null;
    }

    private List<Long> distinct(List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        Set<Long> unique = new LinkedHashSet<>();
        for (Long id : ids) {
            if (id != null) {
                unique.add(id);
            }
        }
        return new ArrayList<>(unique);
    }
}
