package com.mailook.closet.dto;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public class StorageResponse {
    private final Long storageLocationId; // 지정 없음은 null
    private final String name;
    private final long clothesCount;
}
