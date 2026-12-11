package com.mailook.recommend.controller;

import com.mailook.recommend.dto.RecommendationData;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

import com.fasterxml.jackson.databind.node.NullNode;
import com.mailook.global.security.LoginUser;
import com.mailook.recommend.dto.RecommendationDebugRequest;
import com.mailook.recommend.dto.RecommendationOptions;
import com.mailook.recommend.dto.RecommendationView;
import com.mailook.recommend.dto.RecommendedItem;
import com.mailook.recommend.dto.RecommendationWearRequest;
import com.mailook.recommend.service.RecommendationService;
import com.mailook.recommend.service.RuleRecommender;
import com.mailook.wear.dto.WearRecordSaveResponse;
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
        return recommendationService.createRecommendation(LoginUser.userId(jwt), LocalDate.now(ZoneId.of("Asia/Seoul")), request);
    }

    // 로그인한 사용자의 이전 추천을 참고해 다른 조합을 새 버전으로 생성한다.
    @PostMapping(value = "/recommendations/{recommendationId}/regenerate",
            produces = MediaType.APPLICATION_JSON_VALUE)
    public RecommendationView regenerateRecommendation(@AuthenticationPrincipal Jwt jwt,
            @PathVariable("recommendationId") Long recommendationId) {
        return recommendationService.regenerateRecommendation(LoginUser.userId(jwt), recommendationId);
    }

    // 바꾸기(REQ-411). 추천의 입는 옷 한 자리에 대신 입을 수 있는 옷 목록. 보온력이 원래 옷과 가까운 순이다.
    @GetMapping(value = "/recommendations/{recommendationId}/items/{clothesId}/alternatives",
            produces = MediaType.APPLICATION_JSON_VALUE)
    public List<RecommendedItem> alternatives(@AuthenticationPrincipal Jwt jwt,
            @PathVariable("recommendationId") Long recommendationId, @PathVariable("clothesId") Long clothesId) {
        return recommendationService.findAlternatives(LoginUser.userId(jwt), recommendationId, clothesId);
    }

    // "이걸로 입을게요". 오늘 추천을 착용 기록으로 저장한다. 하루 1개, 피드백 전이면 덮어쓰고 뒤면 409.
    // 저장한 뒤로는 오늘 새 추천·다른 조합 보기가 409로 막힌다. 본문은 생략할 수 있다.
    @PostMapping(value = "/recommendations/{recommendationId}/wear-record",
            produces = MediaType.APPLICATION_JSON_VALUE)
    public WearRecordSaveResponse acceptRecommendation(@AuthenticationPrincipal Jwt jwt,
            @PathVariable("recommendationId") Long recommendationId,
            @RequestBody(required = false) RecommendationWearRequest request) {
        return recommendationService.acceptRecommendation(LoginUser.userId(jwt), recommendationId, request);
    }

    // 로그인한 사용자의 추천 재료를 모아, 다음 LLM에 넘길 JSON을 Postman에서 확인한다.
    @PostMapping(value = "/recommendations/debug", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<String> debugRecommendation(
            @AuthenticationPrincipal Jwt jwt, @RequestBody RecommendationDebugRequest request) {
        long userId = LoginUser.userId(jwt);
        RecommendationData data = recommendationService.collectRecommendationData(
                userId, request.getNx(), request.getNy(), request.getForecastAt(),
                request.getOutfitClos(), request.getInnerClos(), request.getIndoorTemps(),
                request.getColdOffset(), request.getHeatOffset(), request.isUnwell());
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON)
                .body(ruleRecommender.toRecommendationJson(data));
    }
}
