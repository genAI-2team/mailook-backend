package com.mailook.place.entity;

import com.mailook.place.enums.PlaceType;
import java.time.LocalTime;

// [변경 전 — 2026-12-04] 장소별 원본 시간만 반환해 출발·도착·귀가 순서를 직접 해석해야 했다.
// [변경 후 — 2026-12-04] 동선의 한 시점을 표현한다. action은 DEPART_HOME, ARRIVE, LEAVE, RETURN_HOME이다.
// 조회 결과용이며 DB 테이블이나 기존 장소 데이터를 변경하지 않는다.
public record RouteEvent(LocalTime time, String action, Long placeId, String name, PlaceType placeType) {
}
