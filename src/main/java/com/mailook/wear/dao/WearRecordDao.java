package com.mailook.wear.dao;

import java.time.LocalDate;
import java.util.List;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import com.mailook.wear.dto.WearRecordResponse;

@Mapper
public interface WearRecordDao {
    List<WearRecordResponse> findHistory(
                @Param("userId") long userId,
                @Param("from") LocalDate from,
                @Param("to") LocalDate to);
}
