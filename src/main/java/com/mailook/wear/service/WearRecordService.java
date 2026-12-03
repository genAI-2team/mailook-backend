package com.mailook.wear.service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.mailook.global.exception.BusinessException;
import com.mailook.global.exception.ErrorCode;
import com.mailook.wear.dao.WearRecordDao;
import com.mailook.wear.dto.WearRecordClothesItem;
import com.mailook.wear.dto.WearRecordHistoryDetail;
import com.mailook.wear.dto.WearRecordResponse;
import com.mailook.wear.entity.WearRecord;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class WearRecordService {
    private final WearRecordDao wearRecordDao;

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public List<WearRecordResponse> findHistory(long userId, LocalDate from, LocalDate to) {
        if (from.isAfter(to)) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "시작일은 종료일보다 늦을 수 없습니다.", null);
        }
        Map<Long, WearRecordResponse> responses = new LinkedHashMap<>();
        for (WearRecord record : wearRecordDao.findHistory(userId, from, to)) {
            WearRecordResponse response = new WearRecordResponse();
            response.setWearRecordId(record.getWearRecordId());
            response.setRecommendationId(record.getRecommendationId());
            response.setWornDate(record.getWornDate());
            response.setClothes(new ArrayList<>());
            responses.put(record.getWearRecordId(), response);
        }

        if (responses.isEmpty()) {
            return List.of();
        }

        for (WearRecordHistoryDetail detail : wearRecordDao.findHistoryDetails(userId, from, to)) {
            WearRecordResponse response = responses.get(detail.getWearRecordId());
            response.setFeedbackPreference(detail.getFeedbackPreference());
            response.setFeedbackMemo(detail.getFeedbackMemo());
            response.setFeelsLike(detail.getFeelsLike());
            if (detail.getClothesId() != null) {
                WearRecordClothesItem clothes = new WearRecordClothesItem();
                clothes.setClothesId(detail.getClothesId());
                clothes.setName(detail.getClothesName());
                response.getClothes().add(clothes);
            }
        }
        return List.copyOf(responses.values());
    }
}
