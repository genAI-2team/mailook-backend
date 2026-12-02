package com.mailook.closet.dto;

import java.math.BigDecimal;
import java.util.List;

import com.mailook.closet.enums.ClothesCategory;
import com.mailook.closet.enums.Material;
import com.mailook.closet.enums.OccasionTag;

import lombok.Getter;
import lombok.Setter;

/** 옷 정보와 보관 항목을 수정하는 요청이다. */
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
    private List<OccasionTag> tags;
    private List<ClothesPieceCreateRequest> pieces;

    public boolean hasClothesInfo() {
        return name != null || category != null || subType != null || material != null
                || clo != null || breathability != null || neckCover != null;
    }
}
