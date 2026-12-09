package com.mailook.closet.dto;

import java.math.BigDecimal;
import java.util.List;

import com.mailook.closet.enums.ClothesCategory;
import com.mailook.closet.enums.Material;
import com.mailook.closet.enums.OccasionTag;
import com.mailook.closet.enums.SeasonUse;
import com.mailook.closet.enums.StorageStatus;

import lombok.Getter;
import lombok.Setter;

/** 옷 수정 시 multipart 요청의 data 부분으로 받는 옷 정보다. */
@Getter
@Setter
public class ClothesUpdateRequest {
    // 고른 한 벌의 보관 위치와 보관 상태. 수정 화면은 바뀌지 않았어도 늘 보낸다.
    // 보관 위치가 null이면 지정 없음이다.
    private Long storageLocationId;
    private StorageStatus storageStatus;
    private String name;
    private ClothesCategory category;
    private String subType;
    private Material material;
    private BigDecimal clo;
    private Integer breathability;
    private Boolean neckCover;
    private Boolean layerable;
    private SeasonUse seasonUse; // 계절 용도. ACCESSORY·SOCKS·SHOES만 쓴다.
    private List<OccasionTag> tags;
    private List<ClothesPieceCreateRequest> pieces; // 새로 추가할 벌의 보관 위치
    private List<ClothesPieceLocationRequest> groupPieces; // 같은 묶음의 이미 있는 다른 벌의 보관 위치
    private List<Long> removedPieceIds; // '몇 벌'을 줄여서 뺄, 같은 묶음의 이미 있는 벌
    private ClothesClassification photoClassification;

}
