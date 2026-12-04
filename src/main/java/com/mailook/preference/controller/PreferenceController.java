package com.mailook.preference.controller;

import java.util.ArrayList;
import java.util.List;
import com.mailook.global.security.LoginUser;
import com.mailook.preference.dto.PreferenceHistoryResponse;
import com.mailook.preference.dto.PreferenceResponse;
import com.mailook.preference.dto.PreferenceTraitResponse;
import com.mailook.preference.dto.PreferenceUpdateRequest;
import com.mailook.preference.entity.Preference;
import com.mailook.preference.entity.PreferenceHistory;
import com.mailook.preference.entity.PreferenceTrait;
import com.mailook.preference.service.PreferenceService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

// 내 성향 처리.
@RestController
@RequestMapping("/api/preferences/me")
public class PreferenceController {

    private static final int RECENT_HISTORY_LIMIT = 3;

    private final PreferenceService preferenceService;

    public PreferenceController(PreferenceService preferenceService) {
        this.preferenceService = preferenceService;
    }

    @GetMapping
    public PreferenceResponse preference(@AuthenticationPrincipal Jwt jwt) {
        Long userId = LoginUser.userId(jwt);
        PreferenceResponse response = toResponse(preferenceService.getPreference(userId));
        response.setSummarizing(preferenceService.isSummarizing(userId));
        return response;
    }

    // 숫자와 문장 거절을 한 요청으로 고친다. 요약 중이면 서비스가 409를 던지고 아무것도 바꾸지 않는다.
    @PatchMapping
    public PreferenceResponse update(@AuthenticationPrincipal Jwt jwt, @RequestBody PreferenceUpdateRequest request) {
        return toResponse(preferenceService.updateByUser(LoginUser.userId(jwt), request));
    }

    // 거절한 문장도 포함한다. 요약 중이어도 막지 않는다.
    @GetMapping("/traits")
    public List<PreferenceTraitResponse> traits(@AuthenticationPrincipal Jwt jwt) {
        List<PreferenceTraitResponse> responses = new ArrayList<>();
        for (PreferenceTrait trait : preferenceService.getTraits(LoginUser.userId(jwt), true)) {
            responses.add(toTraitResponse(trait));
        }
        return responses;
    }

    // 최신순 최근 3건. 요약 중이어도 막지 않는다.
    @GetMapping("/histories")
    public List<PreferenceHistoryResponse> histories(@AuthenticationPrincipal Jwt jwt) {
        List<PreferenceHistoryResponse> responses = new ArrayList<>();
        for (PreferenceHistory history : preferenceService.getHistories(
                LoginUser.userId(jwt), RECENT_HISTORY_LIMIT, 0)) {
            responses.add(toHistoryResponse(history));
        }
        return responses;
    }

    private PreferenceResponse toResponse(Preference preference) {
        PreferenceResponse response = new PreferenceResponse();
        response.setColdOffset(preference.getColdOffset());
        response.setHeatOffset(preference.getHeatOffset());
        response.setWindSensitivity(preference.getWindSensitivity());
        response.setHumidSensitivity(preference.getHumidSensitivity());
        response.setSunSensitivity(preference.getSunSensitivity());
        response.setColdOffsetLocked(preference.isColdOffsetLocked());
        response.setHeatOffsetLocked(preference.isHeatOffsetLocked());
        response.setWindLocked(preference.isWindLocked());
        response.setHumidLocked(preference.isHumidLocked());
        response.setSunLocked(preference.isSunLocked());
        response.setFeedbackCount(preference.getFeedbackCount());
        response.setSummarizedAt(preference.getSummarizedAt());
        return response;
    }

    private PreferenceTraitResponse toTraitResponse(PreferenceTrait trait) {
        PreferenceTraitResponse response = new PreferenceTraitResponse();
        response.setPreferenceTraitId(trait.getPreferenceTraitId());
        response.setContent(trait.getContent());
        response.setEvidenceCount(trait.getEvidenceCount());
        response.setRejected(trait.isRejected());
        return response;
    }

    private PreferenceHistoryResponse toHistoryResponse(PreferenceHistory history) {
        PreferenceHistoryResponse response = new PreferenceHistoryResponse();
        response.setPreferenceHistoryId(history.getPreferenceHistoryId());
        response.setField(history.getField());
        response.setBeforeValue(history.getBeforeValue());
        response.setAfterValue(history.getAfterValue());
        response.setChangedBy(history.getChangedBy());
        response.setReason(history.getReason());
        response.setCreatedAt(history.getCreatedAt());
        return response;
    }
}
