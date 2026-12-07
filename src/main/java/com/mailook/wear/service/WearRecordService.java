package com.mailook.wear.service;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

import org.springframework.stereotype.Service;

import com.mailook.wear.dao.WearRecordDao;
import com.mailook.wear.dto.WearRecordResponse;
import com.mailook.wear.entity.WearRecord;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class WearRecordService {
    private static final ZoneId SEOUL_ZONE = ZoneId.of("Asia/Seoul");
    private static final int HISTORY_LIMIT = 100;

    private final WearRecordDao wearRecordDao;

    // 인증된 사용자의 최근 3개월 기록을 오늘까지 포함하여 최신순 최대 100건 조회한다.
    // 기록이 없으면 빈 목록을 반환하며, DB 조회 예외는 컨트롤러로 전달한다.
    public List<WearRecordResponse> findHistory(long userId) {
        LocalDate today = LocalDate.now(SEOUL_ZONE);
        LocalDate from = today.minusMonths(3);

        return wearRecordDao.findHistory(userId, from, today, HISTORY_LIMIT, 0);
    }

    // 본인의 착용 기록 한 건을 조회한다. 없거나 다른 사용자의 기록이면 null을 반환한다.
    // 목록 조회와 달리 최근 3개월 제한은 적용하지 않는다.
    public WearRecord findOwned(long userId, long wearRecordId) {
        return wearRecordDao.findOwned(userId, wearRecordId);
    }

    // 착용 기록에 연결된 실제 옷 중 clo 값이 있는 옷의 보온력 목록을 조회한다.
    // 해당하는 옷이 없으면 빈 목록을 반환한다. 호출 전에 본인 기록인지 확인해야 한다.
    public List<Double> findClos(long wearRecordId) {
        List<Double> clos = wearRecordDao.findClos(wearRecordId);
        return clos == null ? List.of() : clos;
    }

    // 이 기록에 연결된 옷 ID. 없으면 빈 목록이다. 호출 전에 본인 기록인지 확인해야 한다.
    public List<Long> findClothesIds(long wearRecordId) {
        List<Long> clothesIds = wearRecordDao.findClothesIds(wearRecordId);
        return clothesIds == null ? List.of() : clothesIds;
    }
}
