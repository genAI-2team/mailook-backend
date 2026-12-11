package com.mailook.wear.dto;

import java.util.ArrayList;
import java.util.List;

import com.mailook.closet.enums.OccasionTag;
import lombok.Getter;
import lombok.Setter;

/**
 * 착용 기록 응답의 clothes 목록에 들어가는 옷 한 벌의 조회용 DTO.
 * WearRecordMapper가 착용 기록에 연결된 옷 ID와 옷장에 저장된 이름을 채운다.
 * 착용 기록 화면에서 입었던 옷을 식별하고 이름을 표시하는 데 사용한다.
 * [2026-12-11] 피드백 화면이 지금 붙어 있는 상황 태그를 선택된 상태로 보여 주도록 묶음의 태그도 채운다.
 */
@Getter
@Setter
public class WearRecordClothesItem {
    private Long clothesId;
    private String name;
    private List<OccasionTag> tags = new ArrayList<>();
}
