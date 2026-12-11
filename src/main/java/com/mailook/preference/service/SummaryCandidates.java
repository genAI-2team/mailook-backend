package com.mailook.preference.service;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import com.mailook.preference.dto.SummaryCandidate;
import com.mailook.preference.dto.SummaryItem;

// 항목 후보와 겹침 규칙. DB를 모른다.
public final class SummaryCandidates {

    private static final int SENSITIVITY_MIN = 1;
    private static final int SENSITIVITY_MAX = 3;
    private static final int OFFSET_MIN = -5;
    private static final int OFFSET_MAX = 5;
    // 추위·더위 후보는 한 방향 최대 2칸이다. 중앙값 쪽은 그 차이보다 멀어지지 않는다.
    private static final int MAX_STEP = 2;
    // 코드 제안은 그 방향이 이 건수 이상일 때만 1칸 움직인다.
    private static final int SUGGEST_MIN = 3;
    private static final int OVERLAP_THRESHOLD = 2;

    private SummaryCandidates() {
    }

    // 추위·더위 후보. 중앙값 방향으로는 그 차이만큼만, 반대 방향은 최대 2칸. 중앙값과 같으면 양쪽 최대 2칸. -5~+5 안만 만든다.
    // 방향이 3건 이상이면 그쪽으로 1칸을 제안하고, 아니면 유지다.
    public static SummaryItem offsetCandidates(String field, int current, int median, List<Long> evidence,
            int warmerCount, int lighterCount) {
        int toward = Integer.signum(median - current);
        int towardSteps = Math.min(MAX_STEP, Math.abs(median - current));
        int downLimit = toward < 0 ? towardSteps : MAX_STEP;
        int upLimit = toward > 0 ? towardSteps : MAX_STEP;
        List<SummaryCandidate> options = new ArrayList<>();
        for (int step = -downLimit; step <= upLimit; step++) {
            int after = current + step;
            if (after < OFFSET_MIN || after > OFFSET_MAX) {
                continue;
            }
            options.add(candidate(current, after, false));
        }
        int sideCount = toward > 0 ? warmerCount : lighterCount;
        int suggested = current + toward;
        String suggestion = "keep";
        if (toward != 0 && sideCount >= SUGGEST_MIN
                && suggested >= OFFSET_MIN && suggested <= OFFSET_MAX) {
            suggestion = stepId(current, suggested, false);
        }
        int count = evidence == null ? 0 : evidence.size();
        String reason = "최근 " + count + "건: 더 따뜻하게 " + warmerCount + ", 더 가볍게 " + lighterCount
                + ", 중앙값 " + signed(median);
        if ("keep".equals(suggestion)) {
            reason = reason + ", 엇갈려 유지 제안";
        }
        SummaryItem item = item(field, current, options, suggestion, evidence);
        item.setWarmerCount(warmerCount);
        item.setLighterCount(lighterCount);
        item.setCodeReason(reason);
        return item;
    }

    // 민감도 후보. 제안은 한 칸 위이고, 이미 3이면 유지다. 내리기는 후보로만 둔다.
    public static SummaryItem sensitivityCandidates(String field, int current, List<Long> evidence) {
        List<SummaryCandidate> options = new ArrayList<>();
        options.add(candidate(current, current, true));
        String suggestion = "keep";
        if (current < SENSITIVITY_MAX) {
            options.add(candidate(current, current + 1, true));
            suggestion = "up";
        }
        if (current > SENSITIVITY_MIN) {
            options.add(candidate(current, current - 1, true));
        }
        SummaryItem item = item(field, current, options, suggestion, evidence);
        String reason = factorName(field) + " 피드백 " + (evidence == null ? 0 : evidence.size()) + "건";
        if ("keep".equals(suggestion)) {
            reason = reason + ", 이미 " + SENSITIVITY_MAX;
        }
        item.setCodeReason(reason);
        return item;
    }

    // 사용자가 직접 고친 항목은 코드 제안을 유지로 바꾼다. 후보는 그대로 둔다.
    public static void keepLocked(List<SummaryItem> items) {
        if (items == null) {
            return;
        }
        for (SummaryItem item : items) {
            if (item == null || !item.isLocked()) {
                continue;
            }
            item.setCodeSuggestion("keep");
            String reason = item.getCodeReason() == null ? "" : item.getCodeReason();
            item.setCodeReason(reason + ", 사용자가 직접 고친 값이라 유지 제안");
        }
    }

    // 같은 방향이고 근거가 기준 이상 겹치면 민감도 제안은 두고 보정 제안만 유지로 바꾼다.
    public static void preferSensitivity(List<SummaryItem> items) {
        if (items == null) {
            return;
        }
        for (SummaryItem item : items) {
            int max = 0;
            int demoteShared = 0;
            for (SummaryItem other : items) {
                if (item == other || !paired(item.getField(), other.getField())) {
                    continue;
                }
                int shared = sharedEvidence(item.getEvidence(), other.getEvidence());
                if (shared > max) {
                    max = shared;
                }
                if (isOffset(item.getField()) && blocks(item, afterOf(item, item.getCodeSuggestion()), other, afterOf(other, other.getCodeSuggestion()))) {
                    demoteShared = Math.max(demoteShared, shared);
                }
            }
            item.setOverlapCount(max);
            if (demoteShared > 0) {
                item.setCodeSuggestion("keep");
                item.setCodeReason("민감도와 근거 " + demoteShared + "건이 겹쳐 보정을 유지");
            }
        }
    }

    // 이미 고른 항목과 근거가 겹치고 옷을 같은 방향으로 바꾸면 true.
    public static boolean blocks(SummaryItem chosen, int chosenAfter, SummaryItem next, int nextAfter) {
        if (chosen == null || next == null || !paired(chosen.getField(), next.getField())) {
            return false;
        }
        String left = clothingDirection(chosen.getField(), chosenAfter, chosen.getCurrent());
        String right = clothingDirection(next.getField(), nextAfter, next.getCurrent());
        if (left == null || !left.equals(right)) {
            return false;
        }
        return sharedEvidence(chosen.getEvidence(), next.getEvidence()) >= OVERLAP_THRESHOLD;
    }

    public static int afterOf(SummaryItem item, String optionId) {
        if (item == null || item.getOptions() == null) {
            return 0;
        }
        for (SummaryCandidate option : item.getOptions()) {
            if (option.getOptionId().equals(optionId)) {
                return option.getAfter();
            }
        }
        return item.getCurrent();
    }

    private static SummaryItem item(String field, int current, List<SummaryCandidate> options, String suggestion, List<Long> evidence) {
        SummaryItem item = new SummaryItem();
        item.setItemId(field);
        item.setField(field);
        item.setCurrent(current);
        item.setOptions(options);
        item.setCodeSuggestion(suggestion);
        item.setEvidence(evidence == null ? new ArrayList<>() : new ArrayList<>(evidence));
        return item;
    }

    private static SummaryCandidate candidate(int current, int after, boolean sensitivity) {
        SummaryCandidate option = new SummaryCandidate();
        option.setOptionId(stepId(current, after, sensitivity));
        option.setAfter(after);
        return option;
    }

    private static String stepId(int current, int after, boolean sensitivity) {
        if (after == current) {
            return "keep";
        }
        int step = after - current;
        if (sensitivity) {
            return step > 0 ? "up" : "down";
        }
        if (step > 0) {
            return "up" + step;
        }
        return "down" + (-step);
    }

    private static String signed(int value) {
        if (value > 0) {
            return "+" + value;
        }
        return Integer.toString(value);
    }

    private static String factorName(String field) {
        return switch (field) {
            case "wind_sensitivity" -> "바람";
            case "humid_sensitivity" -> "습도";
            case "sun_sensitivity" -> "햇볕";
            default -> "민감도";
        };
    }

    private static boolean isOffset(String field) {
        return "cold_offset".equals(field) || "heat_offset".equals(field);
    }

    private static boolean paired(String left, String right) {
        if ("cold_offset".equals(left) && "wind_sensitivity".equals(right)) {
            return true;
        }
        if ("wind_sensitivity".equals(left) && "cold_offset".equals(right)) {
            return true;
        }
        if ("heat_offset".equals(left) && ("humid_sensitivity".equals(right) || "sun_sensitivity".equals(right))) {
            return true;
        }
        return ("humid_sensitivity".equals(left) || "sun_sensitivity".equals(left)) && "heat_offset".equals(right);
    }

    // 옷을 두껍게 하면 THICK, 가볍게 하면 LIGHT. 그 방향이 아니면 null.
    private static String clothingDirection(String field, int after, int current) {
        if (after == current) {
            return null;
        }
        if ("cold_offset".equals(field) || "wind_sensitivity".equals(field)) {
            return after > current ? "THICK" : null;
        }
        if ("heat_offset".equals(field)) {
            return after < current ? "LIGHT" : null;
        }
        if ("humid_sensitivity".equals(field) || "sun_sensitivity".equals(field)) {
            return after > current ? "LIGHT" : null;
        }
        return null;
    }

    private static int sharedEvidence(List<Long> left, List<Long> right) {
        Set<Long> ids = new HashSet<>();
        if (left != null) {
            ids.addAll(left);
        }
        int shared = 0;
        if (right == null) {
            return 0;
        }
        for (Long id : right) {
            if (ids.contains(id)) {
                shared++;
            }
        }
        return shared;
    }
}
