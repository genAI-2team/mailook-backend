package com.mailook.closet.service;

import java.util.List;

import org.springframework.stereotype.Service;

import com.mailook.closet.dao.StorageLocationDao;
import com.mailook.closet.dto.StorageLocationResponse;
import com.mailook.closet.entity.StorageLocation;
import com.mailook.global.exception.BusinessException;
import com.mailook.global.exception.ErrorCode;

@Service
public class StorageLocationService {
    private final StorageLocationDao storageLocationDao;

    public StorageLocationService(StorageLocationDao storageLocationDao) {
        this.storageLocationDao = storageLocationDao;
    }

    /** 사용자의 삭제되지 않은 보관 위치를 등록 순서대로 조회한다. */
    public List<StorageLocationResponse> findAll(long userId) {
        return storageLocationDao.findAllByUserId(userId).stream()
                .map(location -> toResponse(location))
                .toList();
    }

    /** 사용자의 보관 위치를 등록하고, 생성된 위치 ID와 이름을 반환한다. */
    public StorageLocationResponse create(long userId, String name) {
        StorageLocation location = new StorageLocation();
        location.setUserId(userId);
        location.setName(validateName(name));
        // 등록 후 DB가 생성한 위치 ID가 location에 설정된다.
        storageLocationDao.insert(location);
        return toResponse(location);
    }

    public StorageLocationResponse update(long userId, long storageLocationId, String name) {
        String trimmedName = validateName(name);
        if (storageLocationDao.update(userId, storageLocationId, trimmedName) == 0) {
            throw new BusinessException(ErrorCode.STORAGE_LOCATION_NOT_FOUND, null);
        }
        return new StorageLocationResponse(storageLocationId, trimmedName);
    }

    private String validateName(String name) {
        String trimmedName = name == null ? "" : name.strip();
        if (trimmedName.isEmpty() || trimmedName.length() > 30) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "보관 위치 이름을 1~30자로 입력해 주세요.", null);
        }
        return trimmedName;
    }

    /** 조회와 등록 응답에 필요한 위치 ID와 이름만 꺼낸다. */
    private static StorageLocationResponse toResponse(StorageLocation location) {
        return new StorageLocationResponse(location.getStorageLocationId(), location.getName());
    }
}
