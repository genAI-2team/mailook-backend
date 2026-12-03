package com.mailook.closet.dto;

import java.util.List;

import com.mailook.closet.enums.OccasionTag;

import lombok.Getter;
import lombok.Setter;

/** 옷에 적용할 상황 태그 목록을 받는다. */
@Getter
@Setter
public class ClothesTagsRequest {
    private List<OccasionTag> tags;
}
