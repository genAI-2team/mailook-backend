package com.mailook.closet.dto;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public class StorageResponse {
    private final Long storageLocationId; // 위치가 없는 옷의 개수 항목은 null
    private final String name;
    private final long clothesCount;
}
