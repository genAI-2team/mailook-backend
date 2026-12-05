package com.mailook.preference.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mailook.ai.preference.PreferenceSummaryTools;
import com.mailook.preference.dao.PreferenceDao;
import com.mailook.preference.dao.PreferenceHistoryDao;
import com.mailook.preference.dao.PreferenceTraitDao;
import com.mailook.preference.dto.SummaryCandidate;
import com.mailook.preference.dto.SummaryFeedback;
import com.mailook.preference.dto.SummaryItem;
import com.mailook.preference.dto.SummaryState;
import com.mailook.preference.dto.SummaryTrait;
import com.mailook.preference.entity.Preference;
import com.mailook.preference.entity.PreferenceHistory;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

class PreferenceSummaryCandidateTest {

    private final PreferenceSummaryTools tools = new PreferenceSummaryTools();

    @Test
    void coldZeroMedianPlus3SuggestsUp1() {
        SummaryItem item = SummaryCandidates.offsetCandidates("cold_offset", 0, 3, List.of(1L, 2L, 3L), 3, 0);
        assertEquals(List.of(-2, -1, 0, 1, 2), afters(item));
        assertEquals(1, suggestionAfter(item));
        assertEquals("up1", item.getCodeSuggestion());
        assertEquals("최근 3건: 더 따뜻하게 3, 더 가볍게 0, 중앙값 +3", item.getCodeReason());
    }

    @Test
    void coldZeroMedianPlus1MixedSuggestsKeep() {
        SummaryItem item = SummaryCandidates.offsetCandidates("cold_offset", 0, 1, List.of(1L, 2L, 3L, 4L), 2, 2);
        assertEquals("keep", item.getCodeSuggestion());
        assertEquals("최근 4건: 더 따뜻하게 2, 더 가볍게 2, 중앙값 +1, 엇갈려 유지 제안", item.getCodeReason());
    }

    @Test
    void coldPlus4MedianPlus5StopsAtMax() {
        SummaryItem item = SummaryCandidates.offsetCandidates("cold_offset", 4, 5, List.of(1L, 2L, 3L), 3, 0);
        assertEquals(List.of(2, 3, 4, 5), afters(item));
        assertEquals("up1", item.getCodeSuggestion());
    }

    @Test
    void coldMinus4MedianMinus5StopsAtMin() {
        SummaryItem item = SummaryCandidates.offsetCandidates("cold_offset", -4, -5, List.of(1L, 2L, 3L), 0, 3);
        assertEquals(List.of(-5, -4, -3, -2), afters(item));
        assertEquals("down1", item.getCodeSuggestion());
    }

    @Test
    void medianMinus1FromZero_stopsAtDown1() {
        SummaryItem item = SummaryCandidates.offsetCandidates("cold_offset", 0, -1, List.of(1L, 2L, 3L), 0, 3);
        assertEquals(List.of(-1, 0, 1, 2), afters(item));
    }

    @Test
    void medianEqualsCurrentSuggestsKeep() {
        SummaryItem item = SummaryCandidates.offsetCandidates("cold_offset", 0, 0, List.of(1L, 2L, 3L), 3, 0);
        assertEquals("keep", item.getCodeSuggestion());
        assertEquals("최근 3건: 더 따뜻하게 3, 더 가볍게 0, 중앙값 0, 엇갈려 유지 제안", item.getCodeReason());
    }

    @Test
    void windAtThree_suggestsKeep() {
        SummaryItem item = SummaryCandidates.sensitivityCandidates("wind_sensitivity", 3, List.of(1L, 2L, 3L));
        assertEquals(List.of(3, 2), afters(item));
        assertEquals("keep", item.getCodeSuggestion());
    }

    @Test
    void differentFromSuggestion_needsEvidence() {
        SummaryState state = new SummaryState();
        state.setItems(List.of(SummaryCandidates.offsetCandidates("cold_offset", 0, 3, List.of(12L), 3, 0)));
        state.setFeedbacks(List.of(feedback(12L)));
        assertEquals("제안과 다른 후보는 근거 피드백이 필요합니다.",
                tools.chooseOption("cold_offset", "up2", "메모가 일관됨", List.of(), state));
        assertTrue(state.getChoices().isEmpty());
    }

    @Test
    void sameDirectionOverlap_rejectsSecond() {
        SummaryItem cold = SummaryCandidates.offsetCandidates("cold_offset", 0, 3, List.of(12L, 15L, 18L), 3, 0);
        SummaryItem wind = SummaryCandidates.sensitivityCandidates("wind_sensitivity", 2, List.of(12L, 15L));
        SummaryState state = new SummaryState();
        state.setItems(List.of(cold, wind));
        assertEquals("골랐습니다.", tools.chooseOption("cold_offset", "up1", "제안", null, state));
        assertEquals("근거가 겹치는 같은 방향 변경은 함께 고를 수 없습니다.",
                tools.chooseOption("wind_sensitivity", "up", "바람", null, state));
        assertEquals(1, state.getChoices().size());
    }

    @Test
    void noChoice_keepsValuesAndLocks() {
        SummaryState state = stateOf(
                SummaryCandidates.offsetCandidates("cold_offset", 0, 3, List.of(1L), 3, 0),
                SummaryCandidates.sensitivityCandidates("wind_sensitivity", 2, List.of(1L)));
        Preference preference = lockedPreference(0, 2);
        PreferenceHistoryDao historyDao = apply(state, preference);
        assertEquals(0, preference.getColdOffset());
        assertEquals(2, preference.getWindSensitivity());
        assertTrue(preference.isColdOffsetLocked());
        assertTrue(preference.isWindLocked());
        verify(historyDao, never()).insert(any());
    }

    @Test
    void staleCurrent_skipsThatItemOnlyAndUnlocksChanged() {
        SummaryItem cold = SummaryCandidates.offsetCandidates("cold_offset", 0, 3, List.of(12L, 15L, 18L), 3, 0);
        SummaryItem wind = SummaryCandidates.sensitivityCandidates("wind_sensitivity", 2, List.of(4L));
        SummaryState state = stateOf(cold, wind);
        state.setFeedbacks(List.of(feedback(12L), feedback(15L), feedback(18L)));
        tools.chooseOption("cold_offset", "up2", "일관됨", List.of(12L, 15L, 18L), state);
        tools.chooseOption("wind_sensitivity", "up", "제안", null, state);
        Preference preference = lockedPreference(1, 2);
        PreferenceHistoryDao historyDao = apply(state, preference);
        assertEquals(1, preference.getColdOffset());
        assertTrue(preference.isColdOffsetLocked());
        assertEquals(3, preference.getWindSensitivity());
        assertFalse(preference.isWindLocked());
        ArgumentCaptor<PreferenceHistory> captor = ArgumentCaptor.forClass(PreferenceHistory.class);
        verify(historyDao, times(1)).insert(captor.capture());
        assertEquals("wind_sensitivity", captor.getValue().getField());
    }

    @Test
    void jsonKeysMatchPrompt() throws Exception {
        SummaryItem item = SummaryCandidates.offsetCandidates("cold_offset", 0, 3, List.of(12L), 3, 0);
        SummaryState state = stateOf(item);
        SummaryFeedback feedback = feedback(12L);
        feedback.setNew(true);
        feedback.setMemo("많이 추웠다");
        state.setFeedbacks(List.of(feedback));
        SummaryTrait trait = new SummaryTrait();
        trait.setPreferenceTraitId(4L);
        trait.setContent("바람이 강한 날 목이 쉽게 시림");
        trait.setRejected(true);
        state.setTraits(List.of(trait));
        String json = new ObjectMapper().writeValueAsString(state);
        assertTrue(json.contains("\"items\""));
        assertTrue(json.contains("\"itemId\""));
        assertTrue(json.contains("\"codeSuggestion\""));
        assertTrue(json.contains("\"codeReason\""));
        assertTrue(json.contains("\"evidence\""));
        assertTrue(json.contains("\"optionId\""));
        assertTrue(json.contains("\"isNew\""));
        assertTrue(json.contains("\"traitId\""));
        assertTrue(json.contains("\"rejected\""));
        assertFalse(json.contains("preferenceTraitId"));
        assertFalse(json.contains("overlapCount"));
        assertFalse(json.contains("evidenceSign"));
        assertFalse(json.contains("sameDirectionCount"));
        assertFalse(json.contains("warmerCount"));
        assertFalse(json.contains("lighterCount"));
        assertFalse(json.contains("\"groups\""));
    }

    private PreferenceHistoryDao apply(SummaryState state, Preference preference) {
        PreferenceDao preferenceDao = Mockito.mock(PreferenceDao.class);
        PreferenceHistoryDao historyDao = Mockito.mock(PreferenceHistoryDao.class);
        when(preferenceDao.selectByUserId(1L)).thenReturn(preference);
        when(preferenceDao.updateAfterSummary(any())).thenReturn(1);
        when(historyDao.insert(any())).thenReturn(1);
        new PreferenceSummaryWriter(preferenceDao, historyDao, Mockito.mock(PreferenceTraitDao.class)).apply(state);
        return historyDao;
    }

    private static SummaryState stateOf(SummaryItem... items) {
        SummaryState state = new SummaryState();
        state.setUserId(1L);
        state.setItems(new ArrayList<>(List.of(items)));
        return state;
    }

    private static Preference lockedPreference(int cold, int wind) {
        Preference preference = new Preference();
        preference.setUserId(1L);
        preference.setColdOffset(cold);
        preference.setWindSensitivity(wind);
        preference.setColdOffsetLocked(true);
        preference.setWindLocked(true);
        return preference;
    }

    private static SummaryFeedback feedback(Long id) {
        SummaryFeedback feedback = new SummaryFeedback();
        feedback.setFeedbackId(id);
        return feedback;
    }

    private static List<Integer> afters(SummaryItem item) {
        return item.getOptions().stream().map(SummaryCandidate::getAfter).toList();
    }

    private static int suggestionAfter(SummaryItem item) {
        return SummaryCandidates.afterOf(item, item.getCodeSuggestion());
    }
}
