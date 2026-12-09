package com.mailook.closet.dto;

import java.math.BigDecimal;

import com.mailook.closet.enums.ClothesCategory;
import com.mailook.closet.enums.SeasonUse;
import com.mailook.closet.enums.StorageStatus;

import lombok.AllArgsConstructor;
import lombok.Getter;

/** GET /api/clothes 응답에서 옷장 카드 한 장을 구성하는 정보다. */
@Getter
@AllArgsConstructor
public class ClothesListItem {
    private final Long clothesId; // 상세 화면으로 이동할 때 쓰는 ID
    private final String name;
    private final ClothesCategory category;
    private final BigDecimal clo; // 카드에 표시할 보온력
    private final SeasonUse seasonUse; // 계절 용도. 액세서리·양말·신발 카드는 막대 대신 이 값을 보여준다.
    private final String imageUrl; // 화면에서 사용할 사진 주소. 사진이 없으면 null
    private final StorageStatus storageStatus;
    private final String storageLocationName; // 보관 위치를 지정하지 않았으면 null
    private final int pieceCount; // 같은 옷 묶음의 벌 수. 카드는 묶음을 한 장으로 보여주고 2벌 이상이면 벌 수를 표시한다.
}
