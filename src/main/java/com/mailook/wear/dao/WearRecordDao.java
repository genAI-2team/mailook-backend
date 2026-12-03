package com.mailook.wear.dao;

import java.time.LocalDate;
import java.util.List;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import com.mailook.wear.dto.WearRecordHistoryDetail;
import com.mailook.wear.entity.WearRecord;

@Mapper
public interface WearRecordDao {
    List<WearRecord> findHistory(
            @Param("userId") long userId,
            @Param("from") LocalDate from,
            @Param("to") LocalDate to);

    List<WearRecordHistoryDetail> findHistoryDetails(
                @Param("userId") long userId,
                @Param("from") LocalDate from,
                @Param("to") LocalDate to);
}
