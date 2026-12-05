package com.mailook.preference.service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import com.mailook.preference.dto.SummaryFeedback;
import com.mailook.feedback.enums.WeatherFactor;

// LLM에 넘길 피드백.
public final class SummaryInputs {

    private static final int WINDOW_LIMIT = 5;
    private static final double MILD_LOW = 18;
    private static final double MILD_HIGH = 22;
    private static final double SPLIT = 20;

    private SummaryInputs() {
    }

    // 이 시각보다 이른 피드백은 그 항목에 세지 않는다.
    // 21일 전, 마지막 직접 수정, 마지막 답 변경 중 가장 늦은 시각이다.
    public record CountSince(
            LocalDateTime cold,
            LocalDateTime heat,
            LocalDateTime wind,
            LocalDateTime humid,
            LocalDateTime sun
    ) {
    }

    public static List<SummaryFeedback> prompt(List<SummaryFeedback> all, LocalDateTime summarizedAt, CountSince since) {
        List<SummaryFeedback> rows = all == null ? List.of() : all;
        Set<Long> ids = new LinkedHashSet<>();
        List<SummaryFeedback> picked = new ArrayList<>();
        add(picked, ids, window(rows, since == null ? null : since.cold(), "COLD"));
        add(picked, ids, window(rows, since == null ? null : since.heat(), "HEAT"));
        add(picked, ids, factorWindow(rows, since == null ? null : since.wind(), WeatherFactor.WIND));
        add(picked, ids, factorWindow(rows, since == null ? null : since.humid(), WeatherFactor.HUMID));
        add(picked, ids, factorWindow(rows, since == null ? null : since.sun(), WeatherFactor.SUN));
        for (SummaryFeedback row : rows) {
            if (isNew(row, summarizedAt) && row.getFeedbackId() != null && ids.add(row.getFeedbackId())) {
                picked.add(row);
            }
        }
        for (SummaryFeedback row : picked) {
            row.setNew(isNew(row, summarizedAt));
        }
        return picked;
    }

    public static boolean isNew(SummaryFeedback row, LocalDateTime summarizedAt) {
        if (summarizedAt == null) {
            return true;
        }
        return row.getCreatedAt() != null && row.getCreatedAt().isAfter(summarizedAt);
    }

    // 체감 18° 초과 22° 미만은 보정 창에서 뺀다. 18°와 22°는 넣는다.
    public static boolean mild(Double feelsLike) {
        if (feelsLike == null) {
            return true;
        }
        return feelsLike > MILD_LOW && feelsLike < MILD_HIGH;
    }

    // 애매한 체감이 아니고, 20° 미만이면 추위, 이상이면 더위 창에 든다.
    public static boolean inOffsetWindow(Double feelsLike, String type) {
        if (mild(feelsLike)) {
            return false;
        }
        boolean cold = feelsLike < SPLIT;
        if ("COLD".equals(type)) {
            return cold;
        }
        if ("HEAT".equals(type)) {
            return !cold;
        }
        return false;
    }

    // 애매한 체감이 아니고, 바람은 20° 미만, 습도·햇볕은 20° 이상일 때 그 요인 창에 든다.
    public static boolean inFactorWindow(Double feelsLike, WeatherFactor factor) {
        if (factor == null || mild(feelsLike)) {
            return false;
        }
        boolean cold = feelsLike < SPLIT;
        if (factor == WeatherFactor.WIND) {
            return cold;
        }
        if (factor == WeatherFactor.HUMID || factor == WeatherFactor.SUN) {
            return !cold;
        }
        return false;
    }

    private static void add(List<SummaryFeedback> picked, Set<Long> ids, List<SummaryFeedback> window) {
        for (SummaryFeedback row : window) {
            if (row.getFeedbackId() != null && ids.add(row.getFeedbackId())) {
                picked.add(row);
            }
        }
    }

    private static List<SummaryFeedback> window(List<SummaryFeedback> rows, LocalDateTime start, String type) {
        List<SummaryFeedback> matched = new ArrayList<>();
        for (SummaryFeedback row : rows) {
            if (row.getCreatedAt() == null || !inOffsetWindow(row.getFeelsLike(), type)) {
                continue;
            }
            if (start != null && !row.getCreatedAt().isAfter(start)) {
                continue;
            }
            matched.add(row);
        }
        return newest(matched);
    }

    private static List<SummaryFeedback> factorWindow(List<SummaryFeedback> rows, LocalDateTime start, WeatherFactor factor) {
        List<SummaryFeedback> matched = new ArrayList<>();
        for (SummaryFeedback row : rows) {
            if (row.getCreatedAt() == null || row.getWeatherFactors() == null || !row.getWeatherFactors().contains(factor)) {
                continue;
            }
            if (start != null && !row.getCreatedAt().isAfter(start)) {
                continue;
            }
            if (!inFactorWindow(row.getFeelsLike(), factor)) {
                continue;
            }
            matched.add(row);
        }
        return newest(matched);
    }

    private static List<SummaryFeedback> newest(List<SummaryFeedback> rows) {
        rows.sort(Comparator.comparing(SummaryFeedback::getCreatedAt).reversed());
        if (rows.size() <= WINDOW_LIMIT) {
            return rows;
        }
        return new ArrayList<>(rows.subList(0, WINDOW_LIMIT));
    }
}
