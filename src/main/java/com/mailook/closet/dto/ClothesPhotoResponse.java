package com.mailook.closet.dto;

import org.springframework.http.MediaType;

import lombok.AllArgsConstructor;
import lombok.Data;

@Data
@AllArgsConstructor
/** 옷 사진의 응답 형식과 실제 파일 데이터를 담는다. */
public class ClothesPhotoResponse {
    private final MediaType contentType; // 응답 헤더에 넣는 사진 형식 (예: image/png)
    private final byte[] bytes; // 응답 본문에 넣는 실제 사진 파일 데이터

    //사진을 읽은 뒤 사진 형식과 데이터가 모두 준비된 상태에서 객체를 만들어서 기본 생성자가 필요없다.
}
