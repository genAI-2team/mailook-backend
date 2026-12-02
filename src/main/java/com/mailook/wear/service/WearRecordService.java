package com.mailook.wear.service;

import java.time.LocalDate;
import java.util.List;

import org.springframework.stereotype.Service;

import com.mailook.global.exception.BusinessException;
import com.mailook.global.exception.ErrorCode;
import com.mailook.wear.dao.WearRecordDao;
import com.mailook.wear.dto.WearRecordResponse;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class WearRecordService {
    private final WearRecordDao wearRecordDao;

    public List<WearRecordResponse> findHistory(long userId, LocalDate from, LocalDate to) {
        if (from.isAfter(to)) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "시작일은 종료일보다 늦을 수 없습니다.", null);
        }
        return wearRecordDao.findHistory(userId, from, to);
    }
}
