package com.mailook.closet.dto;

import java.util.List;

import lombok.AllArgsConstructor;
import lombok.Getter;

// 옷 목록 응답. data로 나간다.
@Getter
@AllArgsConstructor
public class ClothesListResponse {
    private final List<ClothesListItem> items;
    private final int page;
    private final int size;
    private final long total;
}
