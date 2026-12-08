package com.mailook.place.service;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import com.mailook.global.enums.DayOfWeek;
import com.mailook.place.dao.PupdateDAO;
import com.mailook.place.dto.RouteCandidate;
import com.mailook.place.entity.Pupdate;
import com.mailook.place.entity.TodayRoute;
import com.mailook.place.entity.RouteEvent;
import com.mailook.place.enums.PlaceType;
import com.mailook.global.exception.BusinessException;
import com.mailook.global.exception.ErrorCode;
import org.springframework.stereotype.Service;

// 그날 동선. 집 다음에, 그 요일 활동 장소를 도착 시각 순으로 붙인다.
// [2026-12-08] '오늘 동선 바꾸기'로 고른 장소가 있으면 요일 대신 그 장소들로 동선을 만든다.
// 바꾼 동선은 따로 저장하지 않는다. 그 동선으로 만든 추천의 recommendation_weathers(place_id, seq)에 남는다.
@Service
public class RouteService {

    private final PupdateDAO pupdateDao;

    // 도착 시각 순, 같으면 placeId 순. 시각이 없으면 맨 뒤.
    private static final Comparator<Pupdate> ARRIVE_ORDER = Comparator
            .comparing(Pupdate::getArriveTime, Comparator.nullsLast(Comparator.naturalOrder()))
            .thenComparing(Pupdate::getPlaceId, Comparator.nullsLast(Comparator.naturalOrder()));

    public RouteService(PupdateDAO pupdateDao) {
        this.pupdateDao = pupdateDao;
    }

    // [변경 전 — 2026-12-04] Controller에서 JWT의 사용자 ID를 추출해 오늘 동선 조회를 호출했다.
    // [변경 후 — 2026-12-04] 내부 추천·분석 서비스가 대상 userId만 전달한다. JWT·HTTP 요청은 사용하지 않는다.
    // 사용 예: TodayRoute route = routeService.getTodayRoute(userId);
    // 한국 날짜로 장소·요일을 조회해 정렬하며, LLM 전달은 이 서비스를 호출하는 업무 서비스가 담당한다.
    public TodayRoute getTodayRoute(Long userId) {
        return getTodayRoute(userId, (List<Long>) null);
    }

    // [2026-12-08] 오늘 동선. placeIds가 null이면 요일 기본값, 있으면 그 활동 장소들로 만든다(빈 목록이면 집만).
    // 추천 다시 받기와 동선 바꾸기 창의 미리보기가 이 메서드를 쓴다.
    public TodayRoute getTodayRoute(Long userId, List<Long> placeIds) {
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Seoul"));
        // [변경 전 — 2026-12-04] 도착 시각순 장소 목록만 반환했다.
        // return new TodayRoute(today, dayOf(today), getTodayRoute(userId, today));
        // [변경 후 — 2026-12-04] 집 출발·귀가 및 활동 장소 도착·출발을 각각 시간순 이벤트로 만든다.
        List<Pupdate> places = getRoute(userId, today, placeIds);
        List<String> warnings = new ArrayList<>();
        List<RouteEvent> timeline = buildTimeline(places, warnings);
        return new TodayRoute(today, dayOf(today), places, timeline, warnings);
    }

    // [2026-12-04] 시간은 같은 날짜의 LocalTime으로 비교한다. 자정을 넘는 일정은 추정하지 않고 경고한다.
    private List<RouteEvent> buildTimeline(List<Pupdate> places, List<String> warnings) {
        List<RouteEvent> events = new ArrayList<>();
        if (places.isEmpty()) return events;
        Pupdate home = places.stream().filter(p -> p.getPlaceType() == PlaceType.HOME).findFirst().orElse(null);
        if (home == null) {
            warnings.add("집 정보가 없어 활동 장소의 도착·출발만 표시합니다.");
        } else {
            addEvent(events, warnings, home, home.getDepartTime(), "DEPART_HOME", "집 출발");
            if (home.getDepartTime() != null && home.getArriveTime() != null
                    && home.getArriveTime().isBefore(home.getDepartTime())) {
                warnings.add("집 귀가 시간이 출발 시간보다 빠릅니다. 자정을 넘는 일정인지 확인해 주세요.");
            }
        }
        LocalTime previousEnd = null;
        for (Pupdate activity : places) {
            if (activity.getPlaceType() != PlaceType.ACTIVITY) continue;
            LocalTime arrive = activity.getArriveTime();
            // 활동 장소의 depart_time은 현재 모델에서 null이다. 출발은 leave_time을 사용한다.
            LocalTime leave = activity.getLeaveTime();
            addEvent(events, warnings, activity, arrive, "ARRIVE", "도착");
            addEvent(events, warnings, activity, leave, "LEAVE", "출발");
            if (arrive != null && leave != null && leave.isBefore(arrive)) {
                warnings.add(activity.getName() + ": 출발 시간이 도착 시간보다 빠릅니다. 자정을 넘는 일정인지 확인해 주세요.");
            }
            if (arrive != null && previousEnd != null && arrive.isBefore(previousEnd)) {
                warnings.add(activity.getName() + ": 앞선 활동 장소의 체류 시간과 겹칩니다.");
            }
            if (leave != null && (previousEnd == null || leave.isAfter(previousEnd))) previousEnd = leave;
            if (home != null) {
                LocalTime start = home.getDepartTime();
                LocalTime end = home.getArriveTime();
                if (start != null && end != null && !end.isBefore(start)
                        && ((arrive != null && (arrive.isBefore(start) || arrive.isAfter(end)))
                        || (leave != null && (leave.isBefore(start) || leave.isAfter(end))))) {
                    warnings.add(activity.getName() + ": 집 출발부터 귀가까지의 시간 범위를 벗어납니다.");
                }
            }
        }
        if (home != null) addEvent(events, warnings, home, home.getArriveTime(), "RETURN_HOME", "집 귀가");
        // 동일 시각은 입력 순서를 유지한다. 앞 장소의 출발과 다음 장소 도착이 같은 시각이어도 두 이벤트를 보존한다.
        events.sort(Comparator.comparing(RouteEvent::time));
        return events;
    }

    private void addEvent(List<RouteEvent> events, List<String> warnings, Pupdate place,
                          LocalTime time, String action, String label) {
        if (time == null) {
            warnings.add(place.getName() + ": " + label + " 시간이 없어 해당 시점을 표시하지 못합니다.");
            return;
        }
        events.add(new RouteEvent(time, action, place.getPlaceId(), place.getName(), place.getPlaceType()));
    }

    // [2026-12-04] 날짜 지정 메서드는 내부 서비스에서 특정 날짜의 동선을 계산할 때 재사용한다.
    // DAO는 public.places의 본인·미삭제 장소와 public.place_schedules의 활성 요일만 읽는다.
    public List<Pupdate> getTodayRoute(Long userId, LocalDate date) {
        return getRoute(userId, date, null);
    }

    // [2026-12-08] '오늘 동선 바꾸기' 후보. 등록한 활동 장소 전부를 도착 시각 순으로 주고, 그날 원래 가는 곳인지 표시한다.
    public List<RouteCandidate> getRouteCandidates(Long userId, LocalDate date) {
        if (userId == null || userId <= 0) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "동선을 조회할 사용자 ID를 확인해 주세요.", null);
        }
        List<Pupdate> places = pupdateDao.selectMyPlaces(userId);
        if (places == null || places.isEmpty()) {
            return List.of();
        }
        DayOfWeek day = dayOf(date);
        return places.stream()
                .filter(place -> place.getPlaceType() == PlaceType.ACTIVITY)
                .sorted(ARRIVE_ORDER)
                .map(place -> new RouteCandidate(place.getPlaceId(), place.getName(), place.getAddress(),
                        place.getArriveTime(), place.getLeaveTime(), place.getDays(),
                        place.getDays() != null && place.getDays().contains(day)))
                .toList();
    }

    // [2026-12-08] 그날 동선의 장소 목록. placeIds가 null이면 그 요일의 활동 장소, 아니면 고른 활동 장소로 만든다.
    // 고른 장소는 요일과 상관없이 넣는다. 본인의 활동 장소가 아닌 id가 섞이면 거절한다.
    public List<Pupdate> getRoute(Long userId, LocalDate date, List<Long> placeIds) {
        // [변경 전 — 2026-12-04] userId 검사 없이 DAO를 호출한 뒤 date의 null 여부를 검사했다.
        // [변경 후 — 2026-12-04] 내부 호출의 userId 누락·범위 오류는 입력 오류로 거절한다. null 날짜는 조회 전에 빈 목록으로 처리한다.
        if (userId == null || userId <= 0) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "동선을 조회할 사용자 ID를 확인해 주세요.", null);
        }
        if (date == null) {
            return List.of();
        }
        List<Pupdate> places = pupdateDao.selectMyPlaces(userId);
        if (places == null || places.isEmpty()) {
            return List.of();
        }
        DayOfWeek day = dayOf(date);
        Set<Long> picked = placeIds == null ? null : new HashSet<>(placeIds);
        if (picked != null) {
            Set<Long> activityIds = new HashSet<>();
            for (Pupdate place : places) {
                if (place.getPlaceType() == PlaceType.ACTIVITY) activityIds.add(place.getPlaceId());
            }
            if (!activityIds.containsAll(picked)) {
                throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "동선에 넣을 수 없는 장소가 있어요. 장소 목록을 새로 불러와 주세요.", null);
            }
        }
        Pupdate home = null;
        List<Pupdate> activities = new ArrayList<>();
        for (Pupdate place : places) {
            if (place.getPlaceType() == PlaceType.HOME && home == null) {
                home = place;
                continue;
            }
            // [변경 전 — 2026-12-04] 요일만 맞으면 장소 유형에 관계없이 활동 목록에 추가했다.
            // if (place.getDays() != null && place.getDays().contains(day)) {
            // [변경 후 — 2026-12-04] 같은 요일의 ACTIVITY만 모두 포함해 추가 HOME이 활동 목록에 섞이지 않게 한다.
            if (place.getPlaceType() != PlaceType.ACTIVITY) continue;
            // [2026-12-08] 고른 장소가 있으면 요일 대신 그 목록을 따른다.
            boolean included = picked != null
                    ? picked.contains(place.getPlaceId())
                    : place.getDays() != null && place.getDays().contains(day);
            if (included) {
                activities.add(place);
            }
        }
        // 도착 시각이 같으면 placeId 순, 시각 누락은 마지막으로 배치해 결과 순서를 일정하게 유지한다.
        activities.sort(ARRIVE_ORDER);
        List<Pupdate> route = new ArrayList<>();
        if (home != null) {
            route.add(home);
        }
        route.addAll(activities);
        return route;
    }

    private DayOfWeek dayOf(LocalDate date) {
        return switch (date.getDayOfWeek()) {
            case MONDAY -> DayOfWeek.MON;
            case TUESDAY -> DayOfWeek.TUE;
            case WEDNESDAY -> DayOfWeek.WED;
            case THURSDAY -> DayOfWeek.THU;
            case FRIDAY -> DayOfWeek.FRI;
            case SATURDAY -> DayOfWeek.SAT;
            case SUNDAY -> DayOfWeek.SUN;
        };
    }
}
