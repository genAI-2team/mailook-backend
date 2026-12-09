package com.mailook.warmth.service;

import java.util.List;

import com.mailook.wear.enums.InnerLevel;

// 내의 단계의 기준 clo. 추천과 피드백이 같은 값을 쓴다.
public final class InnerClo {
    // 두꺼운 내의(내복). 설계 4장 표: 최정화·이효현(2009) 써멀마네킨 단일의복 보온력(동아일보 재인용).
    public static final double THICK_TOP = 0.25;
    public static final double THICK_BOTTOM = 0.22;
    // 얇은 내의(히트텍 등). ASHRAE 55 의복 표의 Long underwear top 0.20 / bottoms 0.15(12/8 확정).
    // 발열내복이 일반 내복보다 보온력이 높지 않았다는 실측(이효현 외, 한국의류산업학회지 17(4), 2015)과도 맞게 두 단계 차이를 작게 둔다.
    public static final double THIN_TOP = 0.20;
    public static final double THIN_BOTTOM = 0.15;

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
