package com.mailook.wear.service;

import java.time.LocalDate;
import java.util.List;

import org.springframework.stereotype.Service;

import com.mailook.global.exception.BusinessException;
import com.mailook.global.exception.ErrorCode;
import com.mailook.wear.dao.WearRecordDao;
import com.mailook.wear.dto.WearRecordHistory;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class WearRecordService {
    private final WearRecordDao wearRecordDao;

    // 기간 안의 착용 기록을 최신순으로 페이지만큼 돌려준다. 옷, 피드백, 체감온도가 붙어 있다.
    public List<WearRecordHistory> findHistory(long userId, LocalDate from, LocalDate to, int limit, int offset) {
        if (from.isAfter(to)) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "시작일은 종료일보다 늦을 수 없습니다.", null);
        }
        List<WearRecordHistory> records = wearRecordDao.findHistory(userId, from, to, limit, offset);
        return records == null ? List.of() : records;
    }

    // 같은 기간의 착용 기록 수.
    public long countHistory(long userId, LocalDate from, LocalDate to) {
        if (from.isAfter(to)) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "시작일은 종료일보다 늦을 수 없습니다.", null);
        }
        return wearRecordDao.countHistory(userId, from, to);
    }
}
