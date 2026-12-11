package com.mailook.preference.service;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import com.mailook.global.exception.BusinessException;
import com.mailook.global.exception.ErrorCode;
import com.mailook.preference.dao.PreferenceDao;
import com.mailook.preference.dao.PreferenceHistoryDao;
import com.mailook.preference.dao.PreferenceTraitDao;
import com.mailook.preference.dto.PreferenceUpdateRequest;
import com.mailook.preference.dto.PreferenceUpdateRequest.TraitChange;
import com.mailook.preference.entity.Preference;
import com.mailook.preference.entity.PreferenceHistory;
import com.mailook.preference.entity.PreferenceTrait;
import com.mailook.preference.enums.ChangedBy;
import com.mailook.user.enums.SensitivityLevel;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 성향 조회와 사용자가 직접 바꾸는 일만 맡는다. 요약 반영은 PreferenceSummaryWriter.
@Service
public class PreferenceService {

    private static final int OFFSET_MIN = -5;
    private static final int OFFSET_MAX = 5;
    private static final int SENSITIVITY_MIN = 1;
    private static final int SENSITIVITY_MAX = 3;
    private static final int SUMMARIZING_MINUTES = 2;

    private final PreferenceDao preferenceDao;
    private final PreferenceHistoryDao preferenceHistoryDao;
    private final PreferenceTraitDao preferenceTraitDao;

    public PreferenceService(PreferenceDao preferenceDao, PreferenceHistoryDao preferenceHistoryDao,
                             PreferenceTraitDao preferenceTraitDao) {
        this.preferenceDao = preferenceDao;
        this.preferenceHistoryDao = preferenceHistoryDao;
        this.preferenceTraitDao = preferenceTraitDao;
    }

    /*
     * 요약 중 여부는 DB 값(최근 피드백 시각 > summarized_at, 2분 이내)으로 판단한다.
     * 피드백 저장 직후부터 막히고, 메모리 상태가 없어 서버 재시작이나 여러 서버(MSA)에서도 맞는다.
     * 2분은 요약이 실패해 summarized_at이 갱신되지 않아도 영원히 막히지 않게 하는 상한이다.
     * 요약은 하루 한 번이라 넉넉하게 잡았다. 2분을 넘긴 요약은 저장 직전의 before 확인이 막는다.
     */
    public boolean isSummarizing(Long userId) {
        if (userId == null) {
            return false;
        }
        return preferenceDao.isSummarizing(userId, SUMMARIZING_MINUTES);
    }

    // 저장된 피드백 수를 1 늘린다. 성향 줄이 없으면 그대로 둔다.
    public void increaseFeedbackCount(Long userId) {
        if (userId == null) {
            return;
        }
        preferenceDao.increaseFeedbackCount(userId);
    }

    // 기본 설정을 처음 저장할 때 성향을 만든다. 바람·습도·햇볕은 보통(2)으로 둔다.
    // 가입 때 초기값은 이력에 남기지 않는다.
    @Transactional
    public void create(Long userId, SensitivityLevel cold, SensitivityLevel heat) {
        Preference preference = new Preference();
        preference.setUserId(userId);
        preference.setColdOffset(initialOffset("COLD", cold));
        preference.setHeatOffset(initialOffset("HEAT", heat));
        preference.setWindSensitivity(2);
        preference.setHumidSensitivity(2);
        preference.setSunSensitivity(2);
        preferenceDao.insert(preference);
    }

    // [2026-12-11] 성향 줄이 있는지. 기본 설정만 있고 성향 줄이 없는 계정을 가려낼 때 쓴다.
    public boolean exists(Long userId) {
        return preferenceDao.selectByUserId(userId) != null;
    }

    // 보정과 민감도를 가져온다.
    public Preference getPreference(Long userId) {
        return require(userId);
    }

    // 추천에 반영 중인 성향 문장. 사용자가 거절한 문장은 빠진다.
    public List<PreferenceTrait> getActiveTraits(Long userId) {
        return getTraits(userId, false);
    }

    // 성향 문장 목록. includeRejected가 false면 거절한 문장은 빼는다.
    public List<PreferenceTrait> getTraits(Long userId, boolean includeRejected) {
        List<PreferenceTrait> traits = preferenceTraitDao.selectByUser(userId, includeRejected);
        return traits == null ? List.of() : traits;
    }

    // 성향 값이 바뀐 이력. 최신순.
    public List<PreferenceHistory> getHistories(Long userId, int limit, int offset) {
        if (limit < 1 || offset < 0) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, null);
        }
        List<PreferenceHistory> histories = preferenceHistoryDao.selectByUser(userId, limit, offset);
        return histories == null ? List.of() : histories;
    }

    // 사용자가 보낸 숫자만 바꾸고 그 항목을 잠근다. 값이 같으면 이력은 남기지 않는다.
    // traits가 있으면 문장 거절도 같은 트랜잭션에서 바꾼다. 하나라도 실패하면 전부 롤백된다.
    // 요약 중이면 숫자와 문장 모두 바꾸지 않는다.
    @Transactional
    public Preference updateByUser(Long userId, PreferenceUpdateRequest request) {
        if (isSummarizing(userId)) {
            throw new BusinessException(ErrorCode.PREFERENCE_SUMMARIZING, null);
        }
        if (request == null || !hasChange(request)) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, null);
        }
        checkOffset(request.getColdOffset());
        checkOffset(request.getHeatOffset());
        checkSensitivity(request.getWindSensitivity());
        checkSensitivity(request.getHumidSensitivity());
        checkSensitivity(request.getSunSensitivity());
        checkTraits(request.getTraits());

        Preference saved = require(userId);
        boolean changed = false;
        changed |= changeOffset(saved, "cold_offset", request.getColdOffset(), ChangedBy.USER, null, true);
        changed |= changeOffset(saved, "heat_offset", request.getHeatOffset(), ChangedBy.USER, null, true);
        changed |= changeSensitivity(saved, "wind_sensitivity", request.getWindSensitivity(), ChangedBy.USER, null, true);
        changed |= changeSensitivity(saved, "humid_sensitivity", request.getHumidSensitivity(), ChangedBy.USER, null, true);
        changed |= changeSensitivity(saved, "sun_sensitivity", request.getSunSensitivity(), ChangedBy.USER, null, true);
        if (changed) {
            preferenceDao.updateByUser(saved);
        }
        applyTraitChanges(userId, request.getTraits());
        return saved;
    }

    // 보정 설정.
    // type: COLD 또는 HEAT. 추위는 덜 탐 -2 / 비슷 0 / 더 탐 +2, 더위는 덜 탐 +2 / 비슷 0 / 더 탐 -2의 보정이 들어간다.
    // 테이블을 세개 수정하므로 정합성을 위해 @Transactional 처리
    @Transactional
    public void resetOffset(Long userId, String type, SensitivityLevel sensitivity) {
        Preference preference = require(userId);
        String field = offsetField(type);
        int next = initialOffset(type, sensitivity);
        if (changeOffset(preference, field, next, ChangedBy.USER, null, false)) {
            preferenceDao.updateOffsets(preference);
            return;
        }
        // 숫자가 그대로여도 이 시각 이전 피드백은 세지 않도록 이력을 남긴다.
        insertHistory(userId, field, String.valueOf(next), next, ChangedBy.USER, null);
    }

    private Preference require(Long userId) {
        Preference preference = preferenceDao.selectByUserId(userId);
        if (preference == null) {
            throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, null);
        }
        return preference;
    }

    private boolean hasChange(PreferenceUpdateRequest request) {
        return request.getColdOffset() != null
                || request.getHeatOffset() != null
                || request.getWindSensitivity() != null
                || request.getHumidSensitivity() != null
                || request.getSunSensitivity() != null
                || (request.getTraits() != null && !request.getTraits().isEmpty());
    }

    // 항목, id, rejected가 비어 있거나 같은 문장이 두 번이면 거절한다.
    private void checkTraits(List<TraitChange> traits) {
        if (traits == null || traits.isEmpty()) {
            return;
        }
        Set<Long> ids = new HashSet<>();
        for (TraitChange change : traits) {
            if (change == null || change.getPreferenceTraitId() == null || change.getRejected() == null
                    || !ids.add(change.getPreferenceTraitId())) {
                throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, null);
            }
        }
    }

    // 본인 문장만 바꾼다. 거절 값이 같으면 건너뛴다.
    private void applyTraitChanges(Long userId, List<TraitChange> traits) {
        if (traits == null || traits.isEmpty()) {
            return;
        }
        for (TraitChange change : traits) {
            PreferenceTrait trait = preferenceTraitDao.selectById(change.getPreferenceTraitId());
            if (trait == null || !userId.equals(trait.getUserId())) {
                throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, null);
            }
            if (trait.isRejected() == change.getRejected()) {
                continue;
            }
            preferenceTraitDao.updateRejected(change.getPreferenceTraitId(), userId, change.getRejected());
        }
    }

    // 값이 같으면 잠그거나 이력을 남기지 않는다. lock이 true일 때만 그 항목을 잠근다.
    private boolean changeOffset(Preference preference, String field, Integer next, ChangedBy changedBy, String reason, boolean lock) {
        if (next == null) {
            return false;
        }
        int before = currentOffset(preference, field);
        if (before == next) {
            return false;
        }
        if ("cold_offset".equals(field)) {
            preference.setColdOffset(next);
            if (lock) {
                preference.setColdOffsetLocked(true);
            }
        } else {
            preference.setHeatOffset(next);
            if (lock) {
                preference.setHeatOffsetLocked(true);
            }
        }
        insertHistory(preference.getUserId(), field, String.valueOf(before), next, changedBy, reason);
        return true;
    }

    private boolean changeSensitivity(Preference preference, String field, Integer next, ChangedBy changedBy, String reason, boolean lock) {
        if (next == null) {
            return false;
        }
        int before = currentSensitivity(preference, field);
        if (before == next) {
            return false;
        }
        if ("wind_sensitivity".equals(field)) {
            preference.setWindSensitivity(next);
            if (lock) {
                preference.setWindLocked(true);
            }
        } else if ("humid_sensitivity".equals(field)) {
            preference.setHumidSensitivity(next);
            if (lock) {
                preference.setHumidLocked(true);
            }
        } else {
            preference.setSunSensitivity(next);
            if (lock) {
                preference.setSunLocked(true);
            }
        }
        insertHistory(preference.getUserId(), field, String.valueOf(before), next, changedBy, reason);
        return true;
    }

    private int currentOffset(Preference preference, String field) {
        if ("cold_offset".equals(field)) {
            return preference.getColdOffset();
        }
        return preference.getHeatOffset();
    }

    private int currentSensitivity(Preference preference, String field) {
        if ("wind_sensitivity".equals(field)) {
            return preference.getWindSensitivity();
        }
        if ("humid_sensitivity".equals(field)) {
            return preference.getHumidSensitivity();
        }
        return preference.getSunSensitivity();
    }

    private String offsetField(String type) {
        if ("COLD".equals(type)) {
            return "cold_offset";
        }
        if ("HEAT".equals(type)) {
            return "heat_offset";
        }
        throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, null);
    }

    private void checkOffset(Integer offset) {
        if (offset != null && (offset < OFFSET_MIN || offset > OFFSET_MAX)) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, null);
        }
    }

    private void checkSensitivity(Integer sensitivity) {
        if (sensitivity != null && (sensitivity < SENSITIVITY_MIN || sensitivity > SENSITIVITY_MAX)) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, null);
        }
    }

    private void insertHistory(Long userId, String field, String before, int after, ChangedBy changedBy, String reason) {
        PreferenceHistory history = new PreferenceHistory();
        history.setUserId(userId);
        history.setField(field);
        history.setBeforeValue(before);
        history.setAfterValue(String.valueOf(after));
        history.setChangedBy(changedBy);
        history.setReason(reason);
        preferenceHistoryDao.insert(history);
    }

    // 초기 보정 설정
    private int initialOffset(String type, SensitivityLevel sensitivity) {
        if ("COLD".equals(type)) {
            if (sensitivity == SensitivityLevel.LESS) {
                return -2;
            }
            if (sensitivity == SensitivityLevel.MORE) {
                return 2;
            }
            return 0;
        }
        if (sensitivity == SensitivityLevel.LESS) {
            return 2;
        }
        if (sensitivity == SensitivityLevel.MORE) {
            return -2;
        }
        return 0;
    }
}
