package com.mailook.closet.dto;

import java.math.BigDecimal;
import java.util.List;

import com.mailook.closet.enums.ClothesCategory;
import com.mailook.closet.enums.Material;
import com.mailook.closet.enums.OccasionTag;
import com.mailook.closet.enums.SeasonUse;
import com.mailook.closet.enums.StorageStatus;

import lombok.AllArgsConstructor;
import lombok.Getter;

// 옷 상세 응답. 엔티티가 아니다.
@Getter
@AllArgsConstructor
public class ClothesDetailResponse {
    private final Long clothesId;
    private final String name;
    private final ClothesCategory category;
    private final String subType;
    private final Material material;
    private final BigDecimal clo;
    private final boolean neckCover;
    private final boolean layerable;
    private final SeasonUse seasonUse; // 계절 용도. ACCESSORY·SOCKS·SHOES만 값이 있고 나머지는 null
    private final Integer breathability;
    private final Long storageLocationId;
    private final String storageLocationName;
    private final StorageStatus storageStatus;
    private final String imageUrl;
    private final boolean userEdited;
    private final List<OccasionTag> tags;
    // 같은 옷 묶음의 모든 벌(이 옷 포함, 등록 순). 한 벌이면 자기 자신 하나다.
    private final List<ClothesPieceResponse> pieces;
}
