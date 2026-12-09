package com.mailook.closet.dto;

import java.math.BigDecimal;
import java.util.List;

import com.mailook.closet.enums.ClothesCategory;
import com.mailook.closet.enums.Material;
import com.mailook.closet.enums.OccasionTag;
import com.mailook.closet.enums.SeasonUse;
import com.mailook.closet.enums.StorageStatus;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 옷 등록 시 multipart 요청의 data 부분으로 받는 옷 정보.
 * 사진 파일은 별도의 image 부분으로 받는다.
 */
@Data 
@AllArgsConstructor 
@NoArgsConstructor 
public class ClothesCreateRequest {
    private String name;  //옷 이름
    private ClothesCategory category;   // 옷 종류 - 큰 카테고리
    private String subType;  // 세부 카테고리
    private Material material;  // 소재

    // 보온력. CARRY_ITEM은 null
    private BigDecimal clo;

    // 통풍 정도(1~3). CARRY_ITEM은 null
    private Integer breathability;

    // 목을 덮는지 여부. TOP과 ONE_PIECE 외에는 false
    private boolean neckCover;

    // 안에 다른 상의를 받쳐 입을 수 있는지. TOP과 ONE_PIECE 외에는 false
    private boolean layerable;
    private SeasonUse seasonUse; // 계절 용도. ACCESSORY·SOCKS·SHOES만 쓴다.

     // null이면 보관 위치 지정 없음
    private Long storageLocationId;

    // 바로 꺼낼 수 있는 상태인가?
    private StorageStatus storageStatus;

    // 사용자가 AI 분류값을 수정했는지 여부
    private boolean userEdited;

    private List<OccasionTag> tags;

    // 여러 벌 등록 시 첫 번째 벌을 포함한 각 벌의 보관 위치
    private List<ClothesPieceCreateRequest> pieces;
}
