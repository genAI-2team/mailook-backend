package com.mailook.closet.service;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.mailook.closet.dao.StorageLocationDao;
import com.mailook.closet.entity.StorageLocation;
import com.mailook.global.exception.BusinessException;
import com.mailook.global.exception.ErrorCode;

/** 사용자의 보관 위치를 조회·등록·수정·삭제한다. */
@Service
public class StorageLocationService {
    private final StorageLocationDao storageDao;

    public StorageLocationService(StorageLocationDao storageDao) {
        this.storageDao = storageDao;
    }

    /** 사용자의 보관 위치를 등록하고 저장된 줄을 반환한다. */
    public StorageLocation create(long userId, String name) {
        StorageLocation location = new StorageLocation();
        location.setUserId(userId);
        location.setName(validateName(name));
        // 등록 후 DB가 생성한 위치 ID가 location에 설정된다.
        storageDao.insert(location);
        return location;
    }

    /** 본인 소유의 활성 보관 위치 이름을 바꾸고 저장된 줄을 반환한다. */
    @Transactional
    public StorageLocation update(long userId, long storageLocationId, String name) {
        String trimmedName = validateName(name);
        if (storageDao.update(userId, storageLocationId, trimmedName) == 0) {
            throw new BusinessException(ErrorCode.STORAGE_LOCATION_NOT_FOUND, null);
        }
        StorageLocation location = storageDao.findById(userId, storageLocationId);
        if (location == null) {
            throw new BusinessException(ErrorCode.STORAGE_LOCATION_NOT_FOUND, null);
        }
        return location;
    }

    public long countClothes(long userId, Long storageLocationId) {
        return storageDao.countClothesAtLocation(userId, storageLocationId);
    }

    public StorageLocation find(long userId, Long storageLocationId) {
        if (storageLocationId == null) {
            return null;
        }
        return storageDao.findById(userId, storageLocationId);
    }

    public List<StorageLocation> findLocations(long userId) {
        List<StorageLocation> locations = storageDao.findAllByUserId(userId);
        return locations == null ? List.of() : locations;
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

    // 앞뒤 공백을 제거하고 길이를 검사한다.
    private String validateName(String name) {
        String trimmedName = name == null ? "" : name.strip();
        if (trimmedName.isEmpty() || trimmedName.length() > 30) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "보관 위치 이름을 1~30자로 입력해 주세요.", null);
        }
        return trimmedName;
    }

}
