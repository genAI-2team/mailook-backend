package com.mailook.closet.service;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.mailook.closet.dao.StorageDao;
import com.mailook.closet.dto.StorageResponse;
import com.mailook.closet.entity.StorageLocation;
import com.mailook.global.exception.BusinessException;
import com.mailook.global.exception.ErrorCode;

@Service
public class StorageService {
    private static final String UNASSIGNED_NAME = "지정 없음";
    private final StorageDao storageDao;

    public StorageService(StorageDao storageDao) {
        this.storageDao = storageDao;
    }

    /** 사용자의 삭제되지 않은 보관 위치를 등록 순서대로 조회한다. */
    public List<StorageResponse> findAll(long userId) {
        return storageDao.findAllWithClothesCount(userId, UNASSIGNED_NAME).stream()
                .map(location -> toResponse(location))
                .toList();
    }

    /** 사용자의 보관 위치를 등록하고, 생성된 위치 ID와 이름을 반환한다. */
    public StorageResponse create(long userId, String name) {
        StorageLocation location = new StorageLocation();
        location.setUserId(userId);
        location.setName(validateName(name));
        // 등록 후 DB가 생성한 위치 ID가 location에 설정된다.
        storageDao.insert(location);
        return toResponse(location);
    }

    @Transactional
    public StorageResponse update(long userId, long storageLocationId, String name) {
        String trimmedName = validateName(name);
        if (storageDao.update(userId, storageLocationId, trimmedName) == 0) {
            throw new BusinessException(ErrorCode.STORAGE_LOCATION_NOT_FOUND, null);
        }
        return toResponse(storageDao.findWithClothesCount(userId, storageLocationId));
    }

    private StorageResponse toResponse(StorageLocation location) {
        return new StorageResponse(location.getStorageLocationId(), location.getName(), location.getClothesCount());
    }

    @Transactional
    public void delete(long userId, long storageLocationId) {
        if (storageDao.delete(userId, storageLocationId) == 0) {
            throw new BusinessException(ErrorCode.STORAGE_LOCATION_NOT_FOUND, null);
        }
        storageDao.clearClothesLocation(userId, storageLocationId);
    }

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
