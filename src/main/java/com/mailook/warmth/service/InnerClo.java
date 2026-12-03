package com.mailook.warmth.service;

import java.util.List;

import com.mailook.wear.enums.InnerLevel;

// 내의 단계의 기준 clo. 추천과 피드백이 같은 값을 쓴다.
public final class InnerClo {
    // 설계 4장 표의 내복.
    public static final double THICK_TOP = 0.25;
    public static final double THICK_BOTTOM = 0.22;
    // 임시값. 확정 필요
    public static final double THIN_TOP = 0.15;
    public static final double THIN_BOTTOM = 0.12;

    private InnerClo() {
    }

    // NONE이면 더하지 않는다. 입은 옷 목록과 아우터·액세서리를 뺀 목록 양쪽에 호출한다.
    public static void append(List<Double> clos, InnerLevel top, InnerLevel bottom) {
        if (clos == null) {
            return;
        }
        add(clos, top, THICK_TOP, THIN_TOP);
        add(clos, bottom, THICK_BOTTOM, THIN_BOTTOM);
    }

    private static void add(List<Double> clos, InnerLevel level, double thick, double thin) {
        if (level == InnerLevel.THICK) {
            clos.add(thick);
        } else if (level == InnerLevel.THIN) {
            clos.add(thin);
        }
    }
}
