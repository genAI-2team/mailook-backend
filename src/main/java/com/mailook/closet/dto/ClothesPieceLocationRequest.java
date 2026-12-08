package com.mailook.closet.dto;

import lombok.Getter;
import lombok.Setter;

// 옷 수정에서 같은 묶음의 이미 있는 벌 하나의 보관 위치. storageLocationId가 null이면 지정 없음이다.
@Getter
@Setter
public class ClothesPieceLocationRequest {
    private Long clothesId;
    private Long storageLocationId;
}
