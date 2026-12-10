package com.mailook.weather.service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import com.mailook.global.enums.WeatherMoment;
import com.mailook.place.entity.Pupdate;
import com.mailook.place.enums.PlaceEnvironment;
import com.mailook.place.enums.PlaceType;
import com.mailook.weather.dto.OutdoorMoment;
import com.mailook.weather.entity.WeatherSnapshot;
import com.mailook.weather.enums.WeatherCondition;
import com.mailook.weather.enums.WeatherKind;
import org.springframework.stereotype.Service;

// 장소 일정으로 그날 밖에 있는 시점을 만든다. 동선은 부르는 쪽이 넘긴다. 기준 시점을 고르지는 않는다.
@Service
public class OutdoorMomentService {

    private static final double SPLIT_TEMP = 20;
    // 일교차 큼: 기온 차 10° 이상. 바람: 기상청 기준으로 9m/s 이상 '강한 바람', 14m/s 이상 강풍(주의보).
    private static final double BIG_RANGE_TEMP = 10;
    private static final double STRONG_WIND_SPEED = 9;
    private static final double GALE_SPEED = 14;

    private final WeatherService weatherService;

    public OutdoorMomentService(WeatherService weatherService) {
        this.weatherService = weatherService;
    }

    // 동선은 부르는 쪽이 넘긴다.
    // 집 출발을 첫 기준으로 시각을 잡는다. 다음 도착이 앞 장소 도착(첫 장소는 집 출발)보다 이르면 그날부터 하루를 더한다.
    // 한 장소에서 출발이 도착보다 이르면 출발은 도착 다음날이다.
    // 이동 시각은 앞 장소 출발과 다음 장소 도착 중 이른 쪽이다. 겹치지 않으면 앞 장소 출발과 같다.
    // [2026-12-08] 첫 장소 도착이 집 출발보다 이르면 그날은 더 일찍 나간 것으로 보고, 집 출발을 첫 도착 시각으로 당긴다.
    // 집 나가는 시간은 하나뿐인데 활동 장소는 요일마다 달라서 생기는 경우다(예: 평소 07:30 출발, 수요일 학원 07:00 도착).
    // 전에는 첫 도착을 다음 날로 넘겨 오늘 추천이 내일 날씨로 계산됐다. 자정을 넘는 판단은 앞 장소보다 이른 도착에만 한다.
    public List<OutdoorMoment> build(Long userId, LocalDate date, List<Pupdate> route) {
        if (userId == null || date == null || route == null || route.isEmpty()) {
            return List.of();
        }
        Pupdate home = null;
        List<Pupdate> activities = new ArrayList<>();
        for (Pupdate place : route) {
            if (place.getPlaceType() == PlaceType.HOME && home == null) {
                home = place;
                continue;
            }
            activities.add(place);
        }
        if (home == null) {
            return List.of();
        }
        List<OutdoorMoment> moments = new ArrayList<>();
        if (activities.isEmpty()) {
            addExtremes(moments, home, date.atTime(12, 0), date.atTime(18, 0), WeatherMoment.DAYTIME);
            sortByForecastAt(moments);
            number(moments);
            return moments;
        }

        LocalDateTime departAt = roll(date, home.getDepartTime(), null);
        LocalDateTime firstArriveAt = roll(date, activities.getFirst().getArriveTime(), null);
        if (departAt != null && firstArriveAt != null && firstArriveAt.isBefore(departAt)) {
            departAt = firstArriveAt;
        }
        LocalDateTime anchor = departAt;
        List<LocalDateTime> arrives = new ArrayList<>();
        List<LocalDateTime> leaves = new ArrayList<>();
        for (Pupdate activity : activities) {
            LocalDateTime arriveAt = roll(date, activity.getArriveTime(), anchor);
            LocalDateTime leaveAt = roll(date, activity.getLeaveTime(), arriveAt != null ? arriveAt : anchor);
            arrives.add(arriveAt);
            leaves.add(leaveAt);
            anchor = mark(anchor, arriveAt);
        }

        addTravel(moments, home, activities.getFirst(), departAt, WeatherMoment.DEPART);
        for (int index = 0; index < activities.size(); index++) {
            Pupdate activity = activities.get(index);
            if (index > 0) {
                addTravel(moments, activities.get(index - 1), activity,
                        earlier(leaves.get(index - 1), arrives.get(index)), WeatherMoment.MOVE);
            }
            if (activity.getEnvironment() == PlaceEnvironment.OUTDOOR
                    || activity.getEnvironment() == PlaceEnvironment.MIXED) {
                addStay(moments, activity, arrives.get(index), leaves.get(index));
            }
        }
        addTravel(moments, activities.getLast(), home, leaves.getLast(), WeatherMoment.RETURN);
        sortByForecastAt(moments);
        number(moments);
        return moments;
    }

    // [2026-12-08] 홈 날씨 띠용 요약. 추천의 시점 목록(build)과 따로 만든다.
    // build의 이동 시점은 양쪽 장소 중 더 불리한 쪽 날씨라 집 날씨가 빠질 수 있다. 띠는 항상 집에서 시작하도록
    // 집은 출발 시각의 집 좌표 날씨로, 활동 장소는 도착·출발 시각(야외·혼합이면 머무는 동안 매시)의 그 장소 날씨로 본다.
    // 그날 체감이 한 번이라도 20° 미만이면 추운 날로 보고 활동 장소 중 가장 추운 때를, 아니면 가장 더운 때를 고른다.
    public Summary summarize(LocalDate date, List<Pupdate> route) {
        Summary summary = new Summary();
        if (date == null || route == null || route.isEmpty()) {
            return summary;
        }
        Pupdate home = null;
        List<Pupdate> activities = new ArrayList<>();
        for (Pupdate place : route) {
            if (place.getPlaceType() == PlaceType.HOME && home == null) {
                home = place;
                continue;
            }
            activities.add(place);
        }
        if (home == null) {
            return summary;
        }
        if (activities.isEmpty()) {
            // 나갈 곳이 없는 날은 집의 낮 날씨 하나만 보여준다.
            List<Point> daytime = new ArrayList<>();
            for (LocalDateTime hour = date.atTime(12, 0); !hour.isAfter(date.atTime(18, 0)); hour = hour.plusHours(1)) {
                addPoint(daytime, home, hour, WeatherMoment.DAYTIME.name());
            }
            summary.cold = daytime.stream().anyMatch(point -> point.snapshot.getFeelsLike() < SPLIT_TEMP);
            summary.home = extreme(daytime, summary.cold);
            summary.conditions = conditions(daytime);
            return summary;
        }

        LocalDateTime departAt = roll(date, home.getDepartTime(), null);
        LocalDateTime firstArriveAt = roll(date, activities.getFirst().getArriveTime(), null);
        if (departAt != null && firstArriveAt != null && firstArriveAt.isBefore(departAt)) {
            departAt = firstArriveAt;
        }
        List<Point> homePoints = new ArrayList<>();
        if (departAt != null) {
            addPoint(homePoints, home, departAt, WeatherMoment.DEPART.name());
        }
        summary.home = homePoints.isEmpty() ? null : homePoints.getFirst();

        List<Point> candidates = new ArrayList<>();
        LocalDateTime anchor = departAt;
        for (Pupdate activity : activities) {
            LocalDateTime arriveAt = roll(date, activity.getArriveTime(), anchor);
            LocalDateTime leaveAt = roll(date, activity.getLeaveTime(), arriveAt != null ? arriveAt : anchor);
            anchor = mark(anchor, arriveAt);
            if (arriveAt != null) addPoint(candidates, activity, arriveAt, "ARRIVE");
            if (leaveAt != null) addPoint(candidates, activity, leaveAt, "LEAVE");
            boolean outdoor = activity.getEnvironment() == PlaceEnvironment.OUTDOOR
                    || activity.getEnvironment() == PlaceEnvironment.MIXED;
            if (outdoor && arriveAt != null && leaveAt != null) {
                LocalDateTime from = arriveAt.withMinute(0).withSecond(0).withNano(0).plusHours(1);
                for (LocalDateTime hour = from; hour.isBefore(leaveAt); hour = hour.plusHours(1)) {
                    addPoint(candidates, activity, hour, WeatherMoment.STAY_OUTDOOR.name());
                }
            }
        }
        summary.cold = (summary.home != null && summary.home.snapshot.getFeelsLike() < SPLIT_TEMP)
                || candidates.stream().anyMatch(point -> point.snapshot.getFeelsLike() < SPLIT_TEMP);
        summary.peak = extreme(candidates, summary.cold);
        List<Point> all = new ArrayList<>(homePoints);
        all.addAll(candidates);
        summary.conditions = conditions(all);
        return summary;
    }

    // [2026-12-10] 날씨 요약 태그. 띠에 쓰인 시점들(집 출발·활동 장소, 나갈 곳 없는 날은 집 낮 12~18시)만 본다.
    // 일교차는 그 시점들의 기온(체감 아님) 최고·최저 차, 바람은 그 시점들 중 가장 센 풍속으로 정한다.
    private List<WeatherCondition> conditions(List<Point> points) {
        List<WeatherCondition> conditions = new ArrayList<>();
        if (points.isEmpty()) {
            return conditions;
        }
        double min = Double.MAX_VALUE;
        double max = -Double.MAX_VALUE;
        double wind = 0;
        for (Point point : points) {
            min = Math.min(min, point.snapshot.getTemperature());
            max = Math.max(max, point.snapshot.getTemperature());
            wind = Math.max(wind, point.snapshot.getWindSpeed());
        }
        if (max - min >= BIG_RANGE_TEMP) {
            conditions.add(WeatherCondition.BIG_TEMPERATURE_RANGE);
        }
        if (wind >= GALE_SPEED) {
            conditions.add(WeatherCondition.GALE);
        } else if (wind >= STRONG_WIND_SPEED) {
            conditions.add(WeatherCondition.STRONG_WIND);
        }
        return conditions;
    }

    private void addPoint(List<Point> points, Pupdate place, LocalDateTime at, String kind) {
        WeatherSnapshot snapshot = read(place, at);
        if (snapshot == null) {
            return;
        }
        Point point = new Point();
        point.place = place;
        point.kind = kind;
        point.at = at;
        point.snapshot = snapshot;
        points.add(point);
    }

    // 추운 날이면 체감이 가장 낮은 때, 더운 날이면 가장 높은 때. 같으면 이른 시각이 남는다.
    private Point extreme(List<Point> points, boolean cold) {
        Point picked = null;
        for (Point point : points) {
            double value = point.snapshot.getFeelsLike();
            if (picked == null
                    || (cold && value < picked.snapshot.getFeelsLike())
                    || (!cold && value > picked.snapshot.getFeelsLike())) {
                picked = point;
            }
        }
        return picked;
    }

    // 홈 날씨 띠 요약 결과. 컨트롤러가 응답 모양으로 바꾼다.
    public static class Summary {
        public boolean cold;
        public Point home;
        public Point peak;
        public List<WeatherCondition> conditions = new ArrayList<>();
    }

    // 장소·시각·그때의 예보 한 점
    public static class Point {
        public Pupdate place;
        public String kind;
        public LocalDateTime at;
        public WeatherSnapshot snapshot;
    }

    // seq가 시간 순서가 되도록 한다. 같은 시각은 넣은 순서를 유지한다.
    private void sortByForecastAt(List<OutdoorMoment> moments) {
        moments.sort(Comparator.comparing(OutdoorMoment::getForecastAt, Comparator.nullsLast(Comparator.naturalOrder())));
    }

    // 기준 시각이 없으면 그날이다. 기준보다 이르면 그 시각은 다음날이다.
    private LocalDateTime roll(LocalDate date, LocalTime time, LocalDateTime previous) {
        if (time == null) {
            return null;
        }
        LocalDate day = previous == null ? date : previous.toLocalDate();
        LocalDateTime at = day.atTime(time);
        if (previous != null && at.isBefore(previous)) {
            return at.plusDays(1);
        }
        return at;
    }

    private LocalDateTime mark(LocalDateTime cursor, LocalDateTime at) {
        return at == null ? cursor : at;
    }

    private LocalDateTime earlier(LocalDateTime left, LocalDateTime right) {
        if (left == null || right == null) {
            return null;
        }
        return left.isBefore(right) ? left : right;
    }

    // 이동 구간 양쪽 장소의 날씨를 조회해, 조회된 날씨를 각각 목록에 담는다.
    private void addTravel(List<OutdoorMoment> moments, Pupdate from, Pupdate to, LocalDateTime at,
            WeatherMoment kind) {
        if (at == null) {
            return;
        }
        WeatherSnapshot left = read(from, at);
        WeatherSnapshot right = read(to, at);
        if (left != null) {
            moments.add(toMoment(kind, from.getPlaceId(), left));
        }
        if (right != null) {
            moments.add(toMoment(kind, to.getPlaceId(), right));
        }
    }

    // 도착이나 출발이 없으면 건너뛴다. 출발이 도착보다 이르면 도착 다음날로 이미 넘어가 있다.
    private void addStay(List<OutdoorMoment> moments, Pupdate place, LocalDateTime arriveAt, LocalDateTime leaveAt) {
        if (arriveAt == null || leaveAt == null) {
            return;
        }
        addExtremes(moments, place, arriveAt, leaveAt, WeatherMoment.STAY_OUTDOOR);
    }

    // 시작·끝은 정시로 내려 그 사이 매시를 본다. 자정을 넘어도 한 시간씩 이어 간다.
    // 그 가운데 가장 시원한 시각과 가장 더운 시각을 남긴다.
    private void addExtremes(List<OutdoorMoment> moments, Pupdate place, LocalDateTime start, LocalDateTime end,
            WeatherMoment kind) {
        if (start == null || end == null) {
            return;
        }
        LocalDateTime from = start.withMinute(0).withSecond(0).withNano(0);
        LocalDateTime to = end.withMinute(0).withSecond(0).withNano(0);
        WeatherSnapshot coolest = null;
        WeatherSnapshot hottest = null;
        for (LocalDateTime hour = from; !hour.isAfter(to); hour = hour.plusHours(1)) {
            WeatherSnapshot snapshot = read(place, hour);
            if (snapshot == null) {
                continue;
            }
            if (coolest == null || snapshot.getFeelsLike() < coolest.getFeelsLike()) {
                coolest = snapshot;
            }
            if (hottest == null || snapshot.getFeelsLike() > hottest.getFeelsLike()) {
                hottest = snapshot;
            }
        }
        if (coolest == null) {
            return;
        }
        moments.add(toMoment(kind, place.getPlaceId(), coolest));
        moments.add(toMoment(kind, place.getPlaceId(), hottest));
    }

    private WeatherSnapshot pick(WeatherSnapshot left, WeatherSnapshot right) {
        if (left == null) {
            return right;
        }
        if (right == null) {
            return left;
        }
        boolean hasCold = left.getFeelsLike() < SPLIT_TEMP || right.getFeelsLike() < SPLIT_TEMP;
        if (hasCold) {
            return left.getFeelsLike() <= right.getFeelsLike() ? left : right;
        }
        return left.getFeelsLike() >= right.getFeelsLike() ? left : right;
    }

    private WeatherSnapshot read(Pupdate place, LocalDateTime forecastAt) {
        if (place == null || place.getLatitude() == null || place.getLongitude() == null) {
            return null;
        }
        int[] grid = GridConverter.toGrid(place.getLatitude().doubleValue(), place.getLongitude().doubleValue());
        return weatherService.getSnapshot(
                grid[0], grid[1], forecastAt, WeatherKind.FORECAST, LocalDateTime.now());
    }

    private OutdoorMoment toMoment(WeatherMoment kind, Long placeId, WeatherSnapshot snapshot) {
        OutdoorMoment moment = new OutdoorMoment();
        moment.setMoment(kind);
        moment.setPlaceId(placeId);
        moment.setFeelsLike(snapshot.getFeelsLike());
        moment.setNx(snapshot.getNx());
        moment.setNy(snapshot.getNy());
        moment.setForecastAt(snapshot.getForecastAt());
        return moment;
    }

    private void number(List<OutdoorMoment> moments) {
        int seq = 1;
        for (OutdoorMoment moment : moments) {
            moment.setSeq(seq++);
        }
    }
}
