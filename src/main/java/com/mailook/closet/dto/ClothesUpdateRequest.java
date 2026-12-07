package com.mailook.closet.dto;

import java.math.BigDecimal;
import java.util.List;

import com.mailook.closet.enums.ClothesCategory;
import com.mailook.closet.enums.Material;
import com.mailook.closet.enums.OccasionTag;

import lombok.Getter;
import lombok.Setter;

/** 옷 수정 시 multipart 요청의 data 부분으로 받는 옷 정보다. */
@Getter
@Setter
public class ClothesUpdateRequest extends StorageUpdateRequest {
    private String name;
    private ClothesCategory category;
    private String subType;
    private Material material;
    private BigDecimal clo;
    private Integer breathability;
    private Boolean neckCover;
    private Boolean layerable;
    private Boolean winterItem; // 방한용 여부. ACCESSORY·SOCKS·SHOES만 쓴다.
    private List<OccasionTag> tags;
    private List<ClothesPieceCreateRequest> pieces;
    private ClothesClassification photoClassification;

}
