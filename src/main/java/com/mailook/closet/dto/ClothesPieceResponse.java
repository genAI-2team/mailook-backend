package com.mailook.closet.dto;

import com.mailook.closet.enums.StorageStatus;

import lombok.AllArgsConstructor;
import lombok.Getter;

// 같은 옷 묶음의 한 벌. 옷 상세에서 묶음에 몇 벌이 있고 각각 어디에 있는지 보여줄 때 쓴다.
@Getter
@AllArgsConstructor
public class ClothesPieceResponse {
    private final Long clothesId;
    private final Long storageLocationId;
    private final String storageLocationName; // 지정 없음이면 null
    private final StorageStatus storageStatus;
}
