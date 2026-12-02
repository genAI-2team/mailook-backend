package com.mailook.closet.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.mailook.closet.enums.StorageStatus;

import lombok.Getter;

/** 옷의 보관 위치와 보관 상태 변경 요청을 받는다. */
@Getter
public class StorageUpdateRequest {
    @JsonIgnore
    private boolean locationSpecified;
    private Long storageLocationId;
    private StorageStatus storageStatus;

    // 위치 키를 생략하면 기존 값을 유지하고, null을 보내면 지정 없음을 저장한다.
    public void setStorageLocationId(Long storageLocationId) {
        this.locationSpecified = true;
        this.storageLocationId = storageLocationId;
    }

    public void setStorageStatus(StorageStatus storageStatus) {
        //storageStatus: null → 옷이 **꺼내 둔 상태(AVAILABLE)**인지 **보관 중(STORED)**인지 알 수 없어 거부
        if (storageStatus == null) {
            throw new IllegalArgumentException("보관 상태는 비워 둘 수 없습니다.");
        }
        this.storageStatus = storageStatus;
    }
}
