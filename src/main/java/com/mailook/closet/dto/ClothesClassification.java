package com.mailook.closet.dto;

import java.math.BigDecimal;

import com.mailook.closet.enums.ClothesCategory;
import com.mailook.closet.enums.Material;
import com.mailook.closet.enums.SeasonUse;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** AI가 사진에서 추정한 옷 정보다. 등록 전 미리보기와 사진 교체 결과에 사용한다. LLM이 사진을 보고 추정한 값*/
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ClothesClassification {
    private String name; // AI가 제안한 옷 이름
    private ClothesCategory category; // 상의, 하의, 소지품 등의 대분류
    private String subType; // 니트, 코트, 접이식 우산 등의 세부 종류
    private Material material; // AI가 추정한 소재. 판단이 어려우면 ETC
    private BigDecimal clo; // 추정 보온력. 소지품은 null
    private boolean neckCover; // TOP 또는 ONE_PIECE가 목을 덮으면 true
    private boolean layerable; // TOP 또는 ONE_PIECE를 안에 받쳐 입을 수 있으면 true
    private SeasonUse seasonUse; // 계절 용도. ACCESSORY·SOCKS·SHOES만 NORMAL/WINTER/SUMMER, 나머지는 null
    private Integer breathability; // 추정 통풍 정도. 1(낮음)부터 3(높음)까지이며 소지품은 null
}
