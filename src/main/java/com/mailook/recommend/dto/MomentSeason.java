package com.mailook.recommend.dto;

import com.mailook.recommend.enums.SeasonGroup;

import lombok.AllArgsConstructor;
import lombok.Getter;

// 출발지·목적지의 체감온도로 판단한 계절 그룹(봄·여름 또는 가을·겨울)을 시점별로 저장한다.
@Getter
@AllArgsConstructor
public class MomentSeason {
    private final int seq;
    private final SeasonGroup seasonGroup;
}
