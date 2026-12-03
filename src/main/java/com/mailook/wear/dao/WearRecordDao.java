package com.mailook.wear.dao;

import java.time.LocalDate;
import java.util.List;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import com.mailook.wear.dto.WearRecordHistory;

@Mapper
public interface WearRecordDao {
    // 기간 안의 착용 기록과 옷, 피드백, 체감온도를 한 번에 조회한다. 기록 단위로 페이지를 자른다.
    List<WearRecordHistory> findHistory(
            @Param("userId") long userId,
            @Param("from") LocalDate from,
            @Param("to") LocalDate to,
            @Param("limit") int limit,
            @Param("offset") int offset);

    // 기간 안의 착용 기록 수.
    long countHistory(
            @Param("userId") long userId,
            @Param("from") LocalDate from,
            @Param("to") LocalDate to);
}
