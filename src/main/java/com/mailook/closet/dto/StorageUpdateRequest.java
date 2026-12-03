package com.mailook.closet.dto;

import com.mailook.closet.enums.StorageStatus;

import lombok.Getter;
import lombok.Setter;

/** 옷의 보관 위치와 보관 상태 변경 요청을 받는다. */
@Getter
@Setter
public class StorageUpdateRequest {
    // 값이 없거나 키를 빼면 지정 없음이다.
    private Long storageLocationId;
    private StorageStatus storageStatus;

}
