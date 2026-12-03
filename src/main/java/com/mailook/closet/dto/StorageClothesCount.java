package com.mailook.closet.dto;

import lombok.Getter;
import lombok.Setter;

/** 보관 위치별 옷 수를 집계한 조회 결과다. 위치 미지정은 ID가 null이다. */
@Getter
@Setter
public class StorageClothesCount {
    private Long storageLocationId;
    private long clothesCount;
}
