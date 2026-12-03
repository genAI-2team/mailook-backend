package com.mailook.ai.classify.dto;

import com.mailook.closet.dto.ClothesClassification;

import lombok.Getter;
import lombok.Setter;

// 모델이 사진 한 장에 대해 돌려주는 응답. 옷이 여러 벌이면 classification은 null이다.
@Getter
@Setter
public class PhotoResult {
    private Boolean multipleItemsAmbiguous;
    private ClothesClassification classification;
}
