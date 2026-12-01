package com.mailook.place.entity;

import com.mailook.global.enums.DayOfWeek;
import java.util.List;
import lombok.Getter;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;

/** 장소·일정 설정 로직 — 2026-11-30 15:11 KST.
 * places 공통 컬럼은 Place에서 상속하고 place_schedules의 활성 요일만 추가한다.
 */
@Getter
@Setter
@Slf4j
public class Pupdate extends Place {
    private List<DayOfWeek> days = List.of();
}
