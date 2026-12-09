package com.mailook.recommend.service;

import org.springframework.stereotype.Service;

import com.mailook.recommend.dao.RecommendationDao;
import com.mailook.recommend.entity.Recommendation;
import com.mailook.recommend.entity.RecommendationWeather;

import lombok.RequiredArgsConstructor;

// 이미 저장된 추천을 읽기만 한다. 다른 도메인(피드백 등)이 추천을 볼 때 쓴다.
// 추천 생성(RecommendationService)은 지난 피드백을 읽으므로, 피드백이 생성 서비스를 받으면 서로 물린다.
// 읽기를 따로 두어 피드백 → 추천 조회, 추천 생성 → 피드백 한 방향씩만 남긴다.
@Service
@RequiredArgsConstructor
public class RecommendationQueryService {

    private final RecommendationDao recommendationDao;

    // 본인 추천 한 건. 없거나 다른 사용자의 추천이면 null이다.
    public Recommendation findOwned(long userId, long recommendationId) {
        return recommendationDao.findByIdAndUserId(recommendationId, userId);
    }

    // 본인 추천의 기준 시점 한 줄. 없으면 null이다. 피드백이 그날 기준 시점과 날씨를 잡을 때 쓴다.
    public RecommendationWeather findDecidingWeather(long userId, long recommendationId) {
        return recommendationDao.findWeathersByRecommendationIdAndUserId(recommendationId, userId).stream()
                .filter(RecommendationWeather::isDeciding).findFirst().orElse(null);
    }
}
