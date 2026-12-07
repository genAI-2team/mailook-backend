// 2026-12-05 추가 - 착용 이미지 생성에 사용할 사진의 형식과 바이트를 담습니다.
package com.mailook.closet.dto;

import org.springframework.http.MediaType;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public class ReferencePhoto {
    private final MediaType contentType;
    private final byte[] bytes;
}
