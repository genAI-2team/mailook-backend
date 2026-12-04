package com.mailook.place.entity;

import com.mailook.global.enums.DayOfWeek;
import java.time.LocalDate;
import java.util.List;

/** [2026-12-04] 내부 추천·분석 서비스가 userId로 조회한 오늘 동선. 별도 테이블에 저장하지 않는 조회 결과다.
 * places는 집(HOME) 출발지 다음에 도착 시간순 활동 장소(ACTIVITY)를 담는다.
 * HOME의 departTime은 출발, arriveTime은 귀가 예정 시간이다.
 * places는 집을 중복 추가하지 않으며, 출발·귀가는 timeline의 별도 이벤트로 표현한다.
 */
// [변경 전 — 2026-12-04] 날짜 지정 서비스는 List<Pupdate>만 반환했고 별도의 오늘 동선 엔티티는 없었다.
// [변경 후 — 2026-12-04] 날짜·요일·정렬된 장소 목록을 묶는 조회 전용 엔티티를 추가한다(DB 테이블 변경 없음).
// [변경 전 — 2026-12-04] date, dayOfWeek, places만 반환했다.
// [변경 후 — 2026-12-04] 원본 장소 목록을 유지하고 시간순 timeline과 일정 누락·충돌 warnings를 추가한다.
public record TodayRoute(LocalDate date, DayOfWeek dayOfWeek, List<Pupdate> places,
                         List<RouteEvent> timeline, List<String> warnings) {
    public TodayRoute {
        places = List.copyOf(places);
        timeline = List.copyOf(timeline);
        warnings = List.copyOf(warnings);
    }
}
