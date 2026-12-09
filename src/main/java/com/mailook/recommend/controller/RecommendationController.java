package com.mailook.recommend.controller;

import java.time.LocalDateTime;
import java.util.List;

import com.fasterxml.jackson.databind.node.NullNode;
import com.mailook.global.security.LoginUser;
import com.mailook.recommend.service.RecommendationService;
import com.mailook.recommend.service.RecommendationService.RecommendationOptions;
import com.mailook.recommend.service.RecommendationService.RecommendationView;
import com.mailook.recommend.service.RuleRecommender;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class RecommendationController {

    private final RecommendationService recommendationService;
    private final RuleRecommender ruleRecommender;

    public RecommendationController(
            RecommendationService recommendationService, RuleRecommender ruleRecommender) {
        this.recommendationService = recommendationService;
        this.ruleRecommender = ruleRecommender;
    }

    // 홈 화면에서 저장된 오늘 추천과 추천 이유를 조회한다. 없으면 JSON null을 반환한다.
    @GetMapping(value = "/recommendations/today", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<?> todayRecommendation(@AuthenticationPrincipal Jwt jwt) {
        RecommendationView recommendation = recommendationService.getTodayRecommendation(LoginUser.userId(jwt));
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON)
                .body(recommendation == null ? NullNode.getInstance() : recommendation);
    }

    // 생략한 상황·몸 상태·동선은 서비스에서 기본값을 채워 새 추천을 생성한다.
    @PostMapping(value = "/recommendations", produces = MediaType.APPLICATION_JSON_VALUE)
    public RecommendationView createRecommendation(@AuthenticationPrincipal Jwt jwt,
            @RequestBody(required = false) RecommendationOptions request) {
        return recommendationService.createRecommendation(LoginUser.userId(jwt), request);
    }

    // 로그인한 사용자의 이전 추천을 참고해 다른 조합을 새 버전으로 생성한다.
    @PostMapping(value = "/recommendations/{recommendationId}/regenerate",
            produces = MediaType.APPLICATION_JSON_VALUE)
    public RecommendationView regenerateRecommendation(@AuthenticationPrincipal Jwt jwt,
            @PathVariable("recommendationId") Long recommendationId) {
        return recommendationService.regenerateRecommendation(LoginUser.userId(jwt), recommendationId);
    }

    // 로그인한 사용자의 추천 재료를 모아, 다음 LLM에 넘길 JSON을 Postman에서 확인한다.
    @PostMapping(value = "/recommendations/debug", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<String> debugRecommendation(
            @AuthenticationPrincipal Jwt jwt, @RequestBody RecommendationDebugRequest request) {
        long userId = LoginUser.userId(jwt);
        RuleRecommender.RecommendationData data = recommendationService.collectRecommendationData(
                userId, request.nx(), request.ny(), request.forecastAt(),
                request.outfitClos(), request.innerClos(), request.indoorTemps(),
                request.coldOffset(), request.heatOffset(), request.unwell());
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON)
                .body(ruleRecommender.toRecommendationJson(data));
    }

    public record RecommendationDebugRequest(
            int nx,
            int ny,
            LocalDateTime forecastAt,
            List<Double> outfitClos,
            List<Double> innerClos,
            List<Double> indoorTemps,
            double coldOffset,
            double heatOffset,
            boolean unwell) {
    }
}
