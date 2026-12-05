package com.mailook.feedback.service;

import java.util.ArrayList;
import java.util.List;
import com.mailook.feedback.enums.PreferenceChoice;
import com.mailook.warmth.service.WarmthCalculator;
import org.springframework.stereotype.Component;

// 피드백 한 건의 보정과, 최근 건으로 움직일 다음 보정.
// 숫자는 보온 계산 모듈을 쓰고, 여기서 다시 식을 만들지 않는다.
@Component
public class DeviationCalculator {

    private static final double ACTIVITY_OUTDOOR = 115;
    private static final double SPLIT_TEMP = 20;
    private static final double EXCLUDE_RATIO = 0.5;
    private static final int SAME_DIRECTION_MIN = 3;
    private static final int STEP_MAX = 1;
    private static final int OFFSET_MIN = -5;
    private static final int OFFSET_MAX = 5;

    private final WarmthCalculator warmthCalculator;

    public DeviationCalculator(WarmthCalculator warmthCalculator) {
        this.warmthCalculator = warmthCalculator;
    }

    // 이번 피드백의 보정. 적용 비율이 0.5 미만(체감 18° 초과 22° 미만)이면 넣지 않는다.
    // 0.36 clo가 맞는 온도보다 더운 날은 옷으로 더 가볍게 할 수 없다. 추천도 그 위에서는 0.36에 고정이므로 피드백 계산도 그 온도로 자른다.
    public Double correction(double feelsLike, double outfitClo, PreferenceChoice preference) {
        double ratio = warmthCalculator.calcApplyRatio(feelsLike);
        if (ratio < EXCLUDE_RATIO) {
            return null;
        }
        double measured = feelsLike;
        if (feelsLike >= SPLIT_TEMP) {
            double floor = warmthCalculator.calcComfortTemp(WarmthCalculator.MIN_REQUIRED_CLO, ACTIVITY_OUTDOOR);
            if (measured > floor) {
                measured = floor;
            }
        }
        double comfort = warmthCalculator.calcComfortTemp(outfitClo, ACTIVITY_OUTDOOR);
        double fit = comfort - (4 * score(preference));
        return (measured - fit) / ratio;
    }

    // 체감 20° 미만이면 추위, 이상이면 더위.
    public String offsetType(double feelsLike) {
        if (feelsLike < SPLIT_TEMP) {
            return "COLD";
        }
        return "HEAT";
    }

    // 같은 부호는 보정 절대값의 부호다. 버튼(더 따뜻하게/더 가볍게) 방향이 아니다. 첫 값이 0이면 0.
    public int sameDirectionCount(List<Double> recentNewestFirst) {
        if (recentNewestFirst == null || recentNewestFirst.isEmpty()) {
            return 0;
        }
        double sign = Math.signum(recentNewestFirst.getFirst());
        if (sign == 0) {
            return 0;
        }
        int count = 0;
        for (double value : recentNewestFirst) {
            if (Math.signum(value) == sign) {
                count++;
            }
        }
        return count;
    }

    // 목표는 중앙값을 정수로 반올림한 값이다. 반올림 결과가 현재 보정과 같으면 null.
    // 이동 방향이 (방금 값 − 현재 보정)의 부호와 다르면 null. 움직일 때는 지금 값에서 최대 1°다.
    public Integer nextOffset(int current, List<Double> recentNewestFirst) {
        if (sameDirectionCount(recentNewestFirst) < SAME_DIRECTION_MIN) {
            return null;
        }
        int target = (int) Math.round(median(recentNewestFirst));
        int delta = target - current;
        if (delta == 0) {
            return null;
        }
        double allowed = recentNewestFirst.getFirst() - current;
        if (Math.signum(delta) != Math.signum(allowed)) {
            return null;
        }
        if (delta > STEP_MAX) {
            delta = STEP_MAX;
        }
        if (delta < -STEP_MAX) {
            delta = -STEP_MAX;
        }
        int next = current + delta;
        if (next > OFFSET_MAX) {
            next = OFFSET_MAX;
        }
        if (next < OFFSET_MIN) {
            next = OFFSET_MIN;
        }
        if (next == current) {
            return null;
        }
        return next;
    }

    // 최근 값이 3건 미만이면 null. 아니면 중앙값을 정수로 반올림한 값이다. 칸 제한은 후보를 만들 때 한다.
    public Integer targetOffset(List<Double> recent) {
        if (recent == null || recent.size() < 3) {
            return null;
        }
        return (int) Math.round(median(recent));
    }

    // 보정이 양수인 건수. 더 따뜻하게 쪽이다.
    public int warmerCount(List<Double> recent) {
        return countSign(recent, 1);
    }

    // 보정이 음수인 건수. 더 가볍게 쪽이다.
    public int lighterCount(List<Double> recent) {
        return countSign(recent, -1);
    }

    private int countSign(List<Double> recent, int sign) {
        if (recent == null) {
            return 0;
        }
        int count = 0;
        for (double value : recent) {
            if ((int) Math.signum(value) == sign) {
                count++;
            }
        }
        return count;
    }

    private double median(List<Double> values) {
        List<Double> sorted = new ArrayList<>(values);
        sorted.sort(Double::compare);
        int size = sorted.size();
        if (size % 2 == 1) {
            return sorted.get(size / 2);
        }
        return (sorted.get(size / 2 - 1) + sorted.get(size / 2)) / 2.0;
    }

    private int score(PreferenceChoice preference) {
        if (preference == PreferenceChoice.WARMER) {
            return 1;
        }
        if (preference == PreferenceChoice.LIGHTER) {
            return -1;
        }
        return 0;
    }
}
