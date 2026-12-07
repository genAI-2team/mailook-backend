package com.mailook.wear.dto;

import com.mailook.closet.enums.ClothesCategory;

import lombok.AllArgsConstructor;
import lombok.Getter;

// 오늘 착용 기록의 옷 한 벌. imageUrl은 옷장 목록과 같은 공개 주소다.
@Getter
@AllArgsConstructor
public class WearRecordTodayClothes {
    private Long clothesId;
    private String name;
    private ClothesCategory category;
    private String imageUrl;
}
