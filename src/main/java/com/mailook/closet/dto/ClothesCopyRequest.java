package com.mailook.closet.dto;

import java.util.List;

import lombok.Getter;
import lombok.Setter;

/** 같은 옷 묶음에 추가할 옷과 각 벌의 보관 위치를 받는다. */
@Getter
@Setter
public class ClothesCopyRequest {
    private List<ClothesPieceCreateRequest> pieces;
}
