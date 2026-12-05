package com.mailook.preference.service;

import java.time.LocalDateTime;
import com.mailook.preference.dao.PreferenceDao;
import com.mailook.preference.dao.PreferenceHistoryDao;
import com.mailook.preference.dao.PreferenceTraitDao;
import com.mailook.preference.dto.SummaryCandidate;
import com.mailook.preference.dto.SummaryChoice;
import com.mailook.preference.dto.SummaryItem;
import com.mailook.preference.dto.SummaryState;
import com.mailook.preference.dto.SummaryTraitDraft;
import com.mailook.preference.entity.Preference;
import com.mailook.preference.entity.PreferenceHistory;
import com.mailook.preference.entity.PreferenceTrait;
import com.mailook.preference.enums.ChangedBy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 요약 결과 저장. 고른 후보, 문장, summarized_at을 이 메서드 하나에서 커밋한다.
@Service
@Slf4j
public class PreferenceSummaryWriter {

    private final PreferenceDao preferenceDao;
    private final PreferenceHistoryDao preferenceHistoryDao;
    private final PreferenceTraitDao preferenceTraitDao;

    public PreferenceSummaryWriter(PreferenceDao preferenceDao, PreferenceHistoryDao preferenceHistoryDao,
                                   PreferenceTraitDao preferenceTraitDao) {
        this.preferenceDao = preferenceDao;
        this.preferenceHistoryDao = preferenceHistoryDao;
        this.preferenceTraitDao = preferenceTraitDao;
    }

    // 하나라도 실패하면 전부 롤백된다. 고르지 않은 항목은 유지로 본다.
    @Transactional
    public void apply(SummaryState state) {
        Preference saved = preferenceDao.selectByUserId(state.getUserId());
        if (saved == null) {
            throw new IllegalStateException("성향 줄이 없습니다.");
        }
        if (state.getItems() != null) {
            for (SummaryItem item : state.getItems()) {
                SummaryCandidate option = chosen(state, item);
                if (option == null || "keep".equals(option.getOptionId()) || option.getAfter() == item.getCurrent()) {
                    log.info("요약 저장 유지 userId={} field={} option={}",
                            state.getUserId(), item.getField(), option == null ? "없음" : option.getOptionId());
                    continue;
                }
                int current = current(saved, item.getField());
                if (current != item.getCurrent()) {
                    log.info("항목 건너뜀 userId={} field={} current={} before={}",
                            state.getUserId(), item.getField(), current, item.getCurrent());
                    continue;
                }
                applyItem(saved, item.getField(), option.getAfter());
                PreferenceHistory row = history(state.getUserId(), item, option.getAfter());
                preferenceHistoryDao.insert(row);
                log.info("요약 저장 항목 userId={} field={} before={} after={} reason={}",
                        row.getUserId(), row.getField(), row.getBeforeValue(), row.getAfterValue(), row.getReason());
            }
        }
        for (SummaryTraitDraft draft : state.getNewTraits()) {
            PreferenceTrait trait = new PreferenceTrait();
            trait.setUserId(state.getUserId());
            trait.setContent(draft.getContent());
            trait.setEvidenceCount(draft.getEvidenceIds().size());
            trait.setRejected(false);
            preferenceTraitDao.insert(trait);
            log.info("요약 저장 문장 userId={} content={} evidence={}",
                    state.getUserId(), draft.getContent(), draft.getEvidenceIds());
        }
        for (SummaryTraitDraft draft : state.getTraitUpdates()) {
            PreferenceTrait trait = preferenceTraitDao.selectById(draft.getTraitId());
            if (trait == null || !state.getUserId().equals(trait.getUserId())) {
                throw new IllegalStateException("성향 문장을 찾지 못했습니다.");
            }
            trait.setContent(draft.getContent());
            trait.setEvidenceCount(trait.getEvidenceCount() + draft.getEvidenceIds().size());
            preferenceTraitDao.updateContent(trait);
            log.info("요약 저장 문장 수정 userId={} traitId={} content={} evidence={} evidenceCount={}",
                    state.getUserId(), draft.getTraitId(), draft.getContent(), draft.getEvidenceIds(), trait.getEvidenceCount());
        }
        saved.setSummarizedAt(LocalDateTime.now());
        preferenceDao.updateAfterSummary(saved);
        log.info("요약 저장 완료 userId={} summarizedAt={}", state.getUserId(), saved.getSummarizedAt());
    }

    // 고른 후보. 없으면 유지.
    private SummaryCandidate chosen(SummaryState state, SummaryItem item) {
        String optionId = "keep";
        if (state.getChoices() != null) {
            for (SummaryChoice choice : state.getChoices()) {
                if (item.getItemId().equals(choice.getItemId())) {
                    optionId = choice.getOptionId();
                    break;
                }
            }
        }
        if (item.getOptions() == null) {
            return null;
        }
        for (SummaryCandidate option : item.getOptions()) {
            if (option.getOptionId().equals(optionId)) {
                return option;
            }
        }
        return null;
    }

    // 적용한 항목 한 건의 변경 이력. changed_by는 AI이고 문장은 코드가 만든다.
    private PreferenceHistory history(Long userId, SummaryItem item, int after) {
        PreferenceHistory history = new PreferenceHistory();
        history.setUserId(userId);
        history.setField(item.getField());
        history.setBeforeValue(String.valueOf(item.getCurrent()));
        history.setAfterValue(String.valueOf(after));
        history.setChangedBy(ChangedBy.AI);
        history.setReason(reason(item, after));
        return history;
    }

    // 이력 문장은 코드가 만든다. 추위·더위는 실제 변경 방향의 건수, 민감도는 근거 건수와 한 단계 올림/내림.
    private static String reason(SummaryItem item, int after) {
        int count = item.getEvidence() == null ? 0 : item.getEvidence().size();
        String field = item.getField();
        if ("wind_sensitivity".equals(field) || "humid_sensitivity".equals(field) || "sun_sensitivity".equals(field)) {
            String step = after - item.getCurrent() > 0 ? "한 단계 올림" : "한 단계 내림";
            if ("wind_sensitivity".equals(field)) {
                return "바람 피드백 " + count + "건 → " + step;
            }
            if ("humid_sensitivity".equals(field)) {
                return "습도 피드백 " + count + "건 → " + step;
            }
            return "햇볕 피드백 " + count + "건 → " + step;
        }
        int delta = after - item.getCurrent();
        int steps = Math.abs(delta);
        if (delta > 0) {
            return "최근 " + count + "건 중 '더 따뜻하게' 쪽 " + item.getWarmerCount() + "건 → " + steps + "도 올림";
        }
        return "최근 " + count + "건 중 '더 가볍게' 쪽 " + item.getLighterCount() + "건 → " + steps + "도 내림";
    }

    // 저장 직전 현재 값. 후보를 만들 때의 current와 다르면 그 항목만 건너뛴다.
    private int current(Preference preference, String field) {
        return switch (field) {
            case "cold_offset" -> preference.getColdOffset();
            case "heat_offset" -> preference.getHeatOffset();
            case "wind_sensitivity" -> preference.getWindSensitivity();
            case "humid_sensitivity" -> preference.getHumidSensitivity();
            case "sun_sensitivity" -> preference.getSunSensitivity();
            default -> throw new IllegalStateException("알 수 없는 항목입니다.");
        };
    }

    // 값이 바뀔 때만 그 항목 잠금을 푼다.
    private void applyItem(Preference preference, String field, int after) {
        switch (field) {
            case "cold_offset" -> {
                preference.setColdOffset(after);
                preference.setColdOffsetLocked(false);
            }
            case "heat_offset" -> {
                preference.setHeatOffset(after);
                preference.setHeatOffsetLocked(false);
            }
            case "wind_sensitivity" -> {
                preference.setWindSensitivity(after);
                preference.setWindLocked(false);
            }
            case "humid_sensitivity" -> {
                preference.setHumidSensitivity(after);
                preference.setHumidLocked(false);
            }
            case "sun_sensitivity" -> {
                preference.setSunSensitivity(after);
                preference.setSunLocked(false);
            }
            default -> throw new IllegalStateException("알 수 없는 항목입니다.");
        }
    }
}
