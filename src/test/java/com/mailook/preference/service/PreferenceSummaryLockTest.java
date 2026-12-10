package com.mailook.preference.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.mailook.ai.preference.PreferenceSummaryTools;
import com.mailook.preference.dao.PreferenceDao;
import com.mailook.preference.dao.PreferenceHistoryDao;
import com.mailook.preference.dao.PreferenceTraitDao;
import com.mailook.preference.dto.SummaryFeedback;
import com.mailook.preference.dto.SummaryItem;
import com.mailook.preference.dto.SummaryState;
import com.mailook.preference.entity.Preference;
import org.junit.jupiter.api.Test;

// 잠긴 항목은 코드 제안만 유지한다. 근거가 있으면 다른 후보를 고를 수 있다.
class PreferenceSummaryLockTest {

    private final PreferenceSummaryTools tools = new PreferenceSummaryTools();

    @Test
    void lockedUp1WithoutEvidence_isRejected() {
        SummaryItem item = lockedCold();
        assertEquals("keep", item.getCodeSuggestion());
        assertTrue(item.getCodeReason().endsWith(", 사용자가 직접 고친 값이라 유지 제안"));
        assertTrue(item.getOptions().stream().anyMatch(option -> "up1".equals(option.getOptionId())));
        SummaryState state = stateOf(item);
        state.setFeedbacks(List.of(feedback(12L)));
        assertEquals("제안과 다른 후보는 근거 피드백이 필요합니다.",
                tools.chooseOption("cold_offset", "up1", "어긋남", List.of(), state));
        assertTrue(state.getChoices().isEmpty());
    }

    @Test
    void lockedUp1WithEvidence_savesAndUnlocks() {
        SummaryItem item = lockedCold();
        SummaryState state = stateOf(item);
        state.setFeedbacks(List.of(feedback(12L)));
        assertEquals("골랐습니다.",
                tools.chooseOption("cold_offset", "up1", "새 피드백이 지금 값과 어긋남", List.of(12L), state));
        Preference preference = new Preference();
        preference.setUserId(1L);
        preference.setColdOffset(0);
        preference.setColdOffsetLocked(true);
        PreferenceDao preferenceDao = mock(PreferenceDao.class);
        when(preferenceDao.selectByUserId(1L)).thenReturn(preference);
        when(preferenceDao.updateAfterSummary(any())).thenReturn(1);
        PreferenceHistoryDao historyDao = mock(PreferenceHistoryDao.class);
        when(historyDao.insert(any())).thenReturn(1);
        new PreferenceSummaryWriter(preferenceDao, historyDao, mock(PreferenceTraitDao.class)).apply(state);
        assertEquals(1, preference.getColdOffset());
        assertFalse(preference.isColdOffsetLocked());
    }

    @Test
    void jsonKeysIncludeLocked() throws Exception {
        SummaryState state = stateOf(lockedCold());
        String json = new ObjectMapper().writeValueAsString(state);
        assertTrue(json.contains("\"locked\":true"));
        assertTrue(json.contains("\"codeSuggestion\":\"keep\""));
        assertFalse(json.contains("warmerCount"));
        assertFalse(json.contains("lighterCount"));
    }

    private static SummaryItem lockedCold() {
        SummaryItem item = SummaryCandidates.offsetCandidates("cold_offset", 0, 3, List.of(12L), 3, 0);
        item.setLocked(true);
        SummaryCandidates.keepLocked(List.of(item));
        return item;
    }

    private static SummaryState stateOf(SummaryItem item) {
        SummaryState state = new SummaryState();
        state.setUserId(1L);
        state.setItems(List.of(item));
        return state;
    }

    private static SummaryFeedback feedback(Long id) {
        SummaryFeedback feedback = new SummaryFeedback();
        feedback.setFeedbackId(id);
        return feedback;
    }
}
