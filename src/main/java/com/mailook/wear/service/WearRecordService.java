package com.mailook.wear.service;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.mailook.closet.entity.Clothes;
import com.mailook.closet.enums.ClothesCategory;
import com.mailook.closet.service.ClothesService;
import com.mailook.global.enums.Situation;
import com.mailook.global.exception.BusinessException;
import com.mailook.global.exception.ErrorCode;
import com.mailook.wear.dao.WearRecordDao;
import com.mailook.wear.dto.WearRecordRequest;
import com.mailook.wear.dto.WearRecordResponse;
import com.mailook.wear.dto.WearRecordSaveResponse;
import com.mailook.wear.dto.WearRecordTodayClothes;
import com.mailook.wear.dto.WearRecordTodayResponse;
import com.mailook.wear.entity.WearRecord;
import com.mailook.wear.enums.InnerLevel;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class WearRecordService {
    private static final ZoneId SEOUL_ZONE = ZoneId.of("Asia/Seoul");
    private static final int HISTORY_LIMIT = 100;
    // 한 번에 기록할 수 있는 옷 수. 겹쳐 입어도 이 안에 들어간다.
    private static final int MAX_CLOTHES = 20;

    private final WearRecordDao wearRecordDao;
    private final ClothesService clothesService;

    // 오늘 입은 옷을 직접 골라 기록한다. 하루 1개이고, 피드백 전이면 덮어쓴다. 피드백 뒤에는 409로 막는다.
    // 추천에서 고른 기록(recommendationId)은 추천 담당 흐름이라 여기서 받지 않는다.
    @Transactional
    public WearRecordSaveResponse saveDirect(long userId, WearRecordRequest request) {
        if (request == null) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, null);
        }
        if (request.getRecommendationId() != null) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE,
                    "추천에서 고른 착용 기록은 이 요청으로 저장하지 않습니다.", null);
        }
        if (request.getSituation() == null) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "오늘 상황을 골라 주세요.", null);
        }
        // 직접 고른 기록이라 추천 연결은 끊는다.
        return save(userId, null, request.getSituation(), validClothesIds(userId, request.getClothesIds()),
                request.getInnerTopLevel(), request.getInnerBottomLevel());
    }

    // 추천에서 "이걸로 입을게요"를 고른 기록. 추천 서비스가 본인·오늘 추천인지 확인한 뒤 부른다.
    // 바꾸기로 자리를 바꾼 조합이면 clothesIds가 추천과 다르고, recommendation_items는 고치지 않는다.
    @Transactional
    public WearRecordSaveResponse saveFromRecommendation(long userId, long recommendationId, Situation situation,
            List<Long> clothesIds, InnerLevel innerTopLevel, InnerLevel innerBottomLevel) {
        return save(userId, recommendationId, situation, validClothesIds(userId, clothesIds),
                innerTopLevel, innerBottomLevel);
    }

    // 하루 1개. 피드백 전이면 덮어쓰고, 피드백 뒤에는 409로 막는다. 직접 기록과 추천 기록이 같은 규칙을 쓴다.
    private WearRecordSaveResponse save(long userId, Long recommendationId, Situation situation,
            List<Long> clothesIds, InnerLevel innerTopLevel, InnerLevel innerBottomLevel) {
        LocalDate today = LocalDate.now(SEOUL_ZONE);
        WearRecord record = wearRecordDao.findByDate(userId, today, true);
        if (record != null && wearRecordDao.hasFeedback(record.getWearRecordId())) {
            throw new BusinessException(ErrorCode.WEAR_RECORD_LOCKED, null);
        }

        boolean overwrite = record != null;
        if (!overwrite) {
            record = new WearRecord();
            record.setUserId(userId);
            record.setWornDate(today);
        }
        // 직접 기록이면 null이라 추천 연결이 끊긴다(아침에 추천을 골랐다가 바꿔 입은 날).
        record.setRecommendationId(recommendationId);
        record.setSituation(situation);
        record.setInnerTopLevel(orNone(innerTopLevel));
        record.setInnerBottomLevel(orNone(innerBottomLevel));

        if (overwrite) {
            wearRecordDao.update(record);
            wearRecordDao.deleteItems(record.getWearRecordId());
        } else {
            try {
                wearRecordDao.insert(record);
            } catch (DuplicateKeyException exception) {
                // 같은 날 저장이 동시에 두 번 들어온 경우. 먼저 들어간 쪽을 남긴다.
                throw new BusinessException(ErrorCode.CONFLICT, exception);
            }
        }
        wearRecordDao.insertItems(record.getWearRecordId(), clothesIds);
        return new WearRecordSaveResponse(record.getWearRecordId(), record.getWornDate());
    }

    // 그날 착용 기록이 있는지. 있으면 그날 추천은 확정이라 추천이 새 추천을 만들지 않는다.
    public boolean exists(long userId, LocalDate wornDate) {
        return wearRecordDao.findByDate(userId, wornDate, false) != null;
    }

    // 오늘 착용 기록. 없으면 null이다.
    public WearRecordTodayResponse findToday(long userId) {
        WearRecord record = wearRecordDao.findByDate(userId, LocalDate.now(SEOUL_ZONE), false);
        if (record == null) {
            return null;
        }
        List<WearRecordTodayClothes> clothes = new ArrayList<>();
        for (Clothes item : wearRecordDao.findClothes(record.getWearRecordId())) {
            clothes.add(new WearRecordTodayClothes(item.getClothesId(), item.getName(), item.getCategory(),
                    clothesService.displayPhotoUrl(item)));
        }
        return new WearRecordTodayResponse(record.getWearRecordId(), record.getWornDate(),
                record.getRecommendationId(), record.getSituation(),
                record.getInnerTopLevel(), record.getInnerBottomLevel(),
                clothes, wearRecordDao.hasFeedback(record.getWearRecordId()));
    }

    // 고른 옷 ID를 검사한다. 같은 ID는 한 번만 남기고, 본인의 지우지 않은 옷이어야 한다.
    // 소지품(CARRY_ITEM)은 챙겨 가는 물건이라 입은 옷으로 기록하지 않는다.
    private List<Long> validClothesIds(long userId, List<Long> requested) {
        if (requested == null || requested.isEmpty()) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "오늘 입은 옷을 골라 주세요.", null);
        }
        LinkedHashSet<Long> unique = new LinkedHashSet<>();
        for (Long clothesId : requested) {
            if (clothesId == null || clothesId <= 0) {
                throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, null);
            }
            unique.add(clothesId);
        }
        if (unique.size() > MAX_CLOTHES) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE,
                    "옷은 한 번에 " + MAX_CLOTHES + "벌까지 기록할 수 있습니다.", null);
        }
        for (Long clothesId : unique) {
            // 없거나 다른 사용자의 옷이면 404 CLOTHES_NOT_FOUND
            Clothes clothes = clothesService.findOwned(userId, clothesId);
            if (clothes.getCategory() == ClothesCategory.CARRY_ITEM) {
                throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE,
                        "소지품은 입은 옷으로 기록하지 않습니다.", null);
            }
        }
        return new ArrayList<>(unique);
    }

    private static InnerLevel orNone(InnerLevel level) {
        return level == null ? InnerLevel.NONE : level;
    }

    // 인증된 사용자의 최근 3개월 기록을 오늘까지 포함하여 최신순 최대 100건 조회한다.
    // 기록이 없으면 빈 목록을 반환하며, DB 조회 예외는 컨트롤러로 전달한다.
    public List<WearRecordResponse> findHistory(long userId) {
        LocalDate today = LocalDate.now(SEOUL_ZONE);
        LocalDate from = today.minusMonths(3);

        return wearRecordDao.findHistory(userId, from, today, HISTORY_LIMIT, 0);
    }

    // 지정 날짜에 실제로 입은 코디 1건을 조회한다. 기록이 없으면 null을 반환한다.
    public WearRecordResponse findByDate(long userId, LocalDate wornDate) {
        List<WearRecordResponse> records = wearRecordDao.findHistory(
                userId, wornDate, wornDate, 1, 0);

        return records.isEmpty() ? null : records.getFirst();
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
