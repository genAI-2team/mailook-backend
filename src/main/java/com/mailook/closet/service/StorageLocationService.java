package com.mailook.closet.service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.mailook.closet.dao.StorageLocationDao;
import com.mailook.closet.dto.StorageResponse;
import com.mailook.closet.entity.StorageLocation;
import com.mailook.global.exception.BusinessException;
import com.mailook.global.exception.ErrorCode;

/** 사용자의 보관 위치를 조회·등록·수정·삭제한다. */
@Service
public class StorageLocationService {
    // 보관 위치가 비어 있는 옷을 보여주는 기본 항목의 이름이다.
    private static final String UNASSIGNED_NAME = "지정 없음";
    private final StorageLocationDao storageDao;

    public StorageLocationService(StorageLocationDao storageDao) {
        this.storageDao = storageDao;
    }

    /** 활성 보관 위치를 위치별 옷 수와 함께 조회한다. 목록 맨 앞에는 '지정 없음' 항목이 온다. */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public List<StorageResponse> findAll(long userId) {
        List<StorageLocation> locations = storageDao.findAllByUserId(userId);
        Map<Long, Long> counts = new HashMap<>();
        for (StorageLocation clothesLocation : storageDao.findClothesLocations(userId)) {
            Long locationId = clothesLocation.getStorageLocationId();
            counts.put(locationId, counts.getOrDefault(locationId, 0L) + 1);
        }

        List<StorageResponse> responses = new ArrayList<>(locations.size() + 1);
        responses.add(new StorageResponse(null, UNASSIGNED_NAME, counts.getOrDefault(null, 0L)));
        for (StorageLocation location : locations) {
            Long locationId = location.getStorageLocationId();
            responses.add(new StorageResponse(locationId, location.getName(), counts.getOrDefault(locationId, 0L)));
        }
        return responses;
    }

    /** 사용자의 보관 위치를 등록하고, 생성된 위치 ID와 이름을 반환한다. */
    public StorageResponse create(long userId, String name) {
        StorageLocation location = new StorageLocation();
        location.setUserId(userId);
        location.setName(validateName(name));
        // 등록 후 DB가 생성한 위치 ID가 location에 설정된다.
        storageDao.insert(location);
        return new StorageResponse(location.getStorageLocationId(), location.getName(), 0);
    }

    /** 본인 소유의 활성 보관 위치 이름을 바꾸고, 변경된 이름과 옷 수를 반환한다. */
    @Transactional
    public StorageResponse update(long userId, long storageLocationId, String name) {
        String trimmedName = validateName(name);
        if (storageDao.update(userId, storageLocationId, trimmedName) == 0) {
            throw new BusinessException(ErrorCode.STORAGE_LOCATION_NOT_FOUND, null);
        }
        // 이름 변경 후 현재 옷 수까지 조회해 응답에 담는다.
        long clothesCount = storageDao.countClothesAtLocation(userId, storageLocationId);
        return new StorageResponse(storageLocationId, trimmedName, clothesCount);
    }

    /** 보관 위치를 논리 삭제하고, 연결된 옷의 위치를 같은 트랜잭션에서 '지정 없음'으로 바꾼다. */
    @Transactional
    public void delete(long userId, long storageLocationId) {
        if (storageDao.delete(userId, storageLocationId) == 0) {
            throw new BusinessException(ErrorCode.STORAGE_LOCATION_NOT_FOUND, null);
        }
        // 옷의 storage_location_id를 null로 바꿔 '지정 없음'에 표시되게 한다.
        storageDao.clearClothesLocation(userId, storageLocationId);
    }

    /** 앞뒤 공백을 제거하고 길이와 기본 항목 이름 사용 여부를 검사한다. */
    private String validateName(String name) {
        String trimmedName = name == null ? "" : name.strip();
        if (trimmedName.isEmpty() || trimmedName.length() > 30) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "보관 위치 이름을 1~30자로 입력해 주세요.", null);
        }
        if (UNASSIGNED_NAME.equals(trimmedName)) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "지정 없음은 기본 보관 항목입니다.", null);
        }
        return trimmedName;
    }

}
