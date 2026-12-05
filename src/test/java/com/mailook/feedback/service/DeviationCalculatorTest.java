package com.mailook.feedback.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import com.mailook.feedback.enums.PreferenceChoice;
import com.mailook.warmth.service.WarmthCalculator;
import org.junit.jupiter.api.Test;

// Spring 컨텍스트 없이 계산기만 검사한다.
class DeviationCalculatorTest {

    private static final double ACTIVITY_OUTDOOR = 115;

    private final WarmthCalculator warmthCalculator = new WarmthCalculator();
    private final DeviationCalculator calculator = new DeviationCalculator(warmthCalculator);

    // 린넨 반팔 0.15, 반바지 0.10, 샌들 0.02
    private double thinOutfitClo() {
        return warmthCalculator.calcOutfitClo(List.of(0.15, 0.10, 0.02));
    }

    @Test
    void hotThinLighter_isNegative() {
        Double value = calculator.correction(35, thinOutfitClo(), PreferenceChoice.LIGHTER);
        assertTrue(value < 0);
    }

    @Test
    void hotThinWarmer_isPositive() {
        Double value = calculator.correction(35, thinOutfitClo(), PreferenceChoice.WARMER);
        assertTrue(value > 0);
    }

    @Test
    void coldFeels_keepsUncappedValue() {
        double outfitClo = thinOutfitClo();
        double ratio = warmthCalculator.calcApplyRatio(5);
        double comfort = warmthCalculator.calcComfortTemp(outfitClo, ACTIVITY_OUTDOOR);
        double lighter = (5 - (comfort - (4 * -1))) / ratio;
        double warmer = (5 - (comfort - (4 * 1))) / ratio;
        assertEquals(lighter, calculator.correction(5, outfitClo, PreferenceChoice.LIGHTER), 1e-9);
        assertEquals(warmer, calculator.correction(5, outfitClo, PreferenceChoice.WARMER), 1e-9);
    }
}
