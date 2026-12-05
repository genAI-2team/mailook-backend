package com.mailook.wear.dao;

import java.time.LocalDate;
import java.util.List;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import com.mailook.wear.dto.WearRecordResponse;
import com.mailook.wear.entity.WearRecord;

@Mapper
public interface WearRecordDao {
    // 기간 안의 착용 기록과 옷, 피드백, 체감온도를 한 번에 조회한다. 기록 단위로 페이지를 자른다.
    List<WearRecordResponse> findHistory(
            @Param("userId") long userId,
            @Param("from") LocalDate from,
            @Param("to") LocalDate to,
            @Param("limit") int limit,
            @Param("offset") int offset);

    // 본인의 착용 기록 한 건을 조회한다. 착용 날짜와 추천 ID를 포함한다.
    // 없거나 다른 사용자의 기록이면 null을 반환하며, 최근 3개월 제한은 적용하지 않는다.
    WearRecord findOwned(
            @Param("userId") long userId,
            @Param("wearRecordId") long wearRecordId);

    // 실제 착용한 옷 중 clo 값이 있는 옷의 보온력 목록을 조회한다.
    // 해당하는 옷이 없으면 빈 목록을 반환한다. 호출 전에 본인 기록인지 확인해야 한다.
    List<Double> findClos(@Param("wearRecordId") long wearRecordId);

    // 기간 안의 착용 기록 수.
    long countHistory(
            @Param("userId") long userId,
            @Param("from") LocalDate from,
            @Param("to") LocalDate to);
}
