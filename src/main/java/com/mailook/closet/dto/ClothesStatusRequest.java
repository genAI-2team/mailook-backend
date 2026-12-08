package com.mailook.closet.dto;

import com.mailook.closet.enums.StorageStatus;

import lombok.Getter;
import lombok.Setter;

// 옷 한 벌의 보관 상태(꺼내 둠 / 보관 중)만 바꾸는 요청. 보관 위치는 건드리지 않는다.
@Getter
@Setter
public class ClothesStatusRequest {
    private StorageStatus storageStatus;
}
