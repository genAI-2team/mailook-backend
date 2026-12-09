package com.mailook.recommend.dto;

import java.util.List;

import com.mailook.closet.entity.Clothes;

import lombok.AllArgsConstructor;
import lombok.Getter;

// 서버가 검증을 마친 코디. 입는 옷, 챙길 것, 겹쳐 입는 조합.
@Getter
@AllArgsConstructor
public class ValidatedOutfit {
    private final List<Clothes> wear;
    private final List<Clothes> bring;
    private final List<LayeringPair> layeringPairs;
}
