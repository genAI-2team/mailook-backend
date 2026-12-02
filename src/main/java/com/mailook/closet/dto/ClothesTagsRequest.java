package com.mailook.closet.dto;

import java.util.List;

import com.mailook.closet.enums.OccasionTag;

public record ClothesTagsRequest(List<OccasionTag> tags) {
}
