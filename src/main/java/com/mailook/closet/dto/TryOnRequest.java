// 2026-12-05 추가 - 착용 이미지 생성에 필요한 전신 사진과 옷 ID 목록을 정의합니다.
package com.mailook.closet.dto;

import java.util.List;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class TryOnRequest {
    // 요청 JSON에 담긴 Base64 전신 사진은 역직렬화 과정에서 바이트 배열로 변환됩니다.
    private byte[] image;
    private List<Long> clothesIds;
}
