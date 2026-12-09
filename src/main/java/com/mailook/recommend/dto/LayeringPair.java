package com.mailook.recommend.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

// LLM이 고른 레이어링 조합을 최종 코디 판단에 전달할 옷 ID 쌍으로 저장한다.
// LLM 응답과 도구 인자로 역직렬화되므로 기본 생성자와 setter를 둔다. Set·contains 비교에 equals를 쓴다.
@Data
@NoArgsConstructor
@AllArgsConstructor
public class LayeringPair {
    private Long innerClothesId;
    private Long outerClothesId;
}
