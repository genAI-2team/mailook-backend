// [2026-12-11] 착용 이미지 생성 전 사진 확인 결과. 모델이 돌려주는 응답이다.
package com.mailook.ai.tryon.dto;

import java.util.List;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class TryOnPhotoCheck {
    // 1번 사진(전신 사진)이 사람인지. 얼굴이 잘리거나 가려져도 몸이 사람이면 true다.
    private Boolean person;
    // 옷·신발·액세서리·소지품이 아닌 사진의 번호(2번부터). 모두 옷이면 빈 목록이다.
    private List<Integer> notClothing;
}
