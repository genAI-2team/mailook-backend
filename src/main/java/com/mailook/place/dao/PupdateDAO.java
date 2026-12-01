package com.mailook.place.dao;

import com.mailook.global.enums.DayOfWeek;
import com.mailook.place.entity.Pupdate;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** 장소·일정 설정 로직 — 2026-11-30 15:11 KST. 4. PupdateMapper.xml의 같은 이름 SQL을 실행한다.
 * 인터페이스는 @Slf4j 대상이 아니며 기존 메소드 추적 AOP가 호출 순서를 기록한다.
 */
@Mapper
public interface PupdateDAO {
    Long lockActiveUser(@Param("userId") Long userId, @Param("email") String email);
    List<Pupdate> selectMyPlaces(@Param("userId") Long userId);
    List<DayOfWeek> selectDays(@Param("placeId") Long placeId);
    Pupdate selectOwnedPlace(@Param("userId") Long userId, @Param("placeId") Long placeId);
    int insertPlace(Pupdate place);
    int updatePlace(Pupdate place);
    int retireSchedules(@Param("placeId") Long placeId);
    int restoreSchedules(@Param("placeId") Long placeId, @Param("days") List<DayOfWeek> days);
    int deletePlace(@Param("userId") Long userId, @Param("placeId") Long placeId);
}
