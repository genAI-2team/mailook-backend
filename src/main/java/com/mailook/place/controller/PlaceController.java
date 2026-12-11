// [변경 후 — 2026-11-28] InfoController → PlaceController; user 패키지에서 place 패키지로 이동.
package com.mailook.place.controller;

import com.mailook.global.security.LoginUser;
import com.mailook.place.dto.PlaceRequest;
import com.mailook.place.dto.PlaceResponse;
import com.mailook.place.dto.RouteCandidate;
import com.mailook.place.service.PlaceService;
import com.mailook.place.service.RouteService;
import com.mailook.place.entity.TodayRoute;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import lombok.extern.slf4j.Slf4j;

/** [2026-12-04] 기본 장소 등록과 userId 기반 오늘 동선 확인 API. 계산은 RouteService에서 처리한다. */
@RestController
// [변경 전 — 2026-11-28] @RequestMapping("/api/auth")
@RequestMapping("/api/places")
@Slf4j
public class PlaceController {
    private final PlaceService placeService;
    private final RouteService routeService;

    // [변경 전 — 2026-12-04] PlaceService만 주입하고 동선은 내부 서비스에서만 조회했다.
    // public PlaceController(PlaceService placeService) { this.placeService = placeService; }
    // [변경 후 — 2026-12-04] Postman 확인용 조회 API에서 기존 RouteService를 재사용하도록 함께 주입한다.
    public PlaceController(PlaceService placeService, RouteService routeService) {
        this.placeService = placeService;
        this.routeService = routeService;
    }

    // [변경 전 — 2026-12-04] JWT에서 LoginUser.userId(jwt)를 추출해 조회했다.
    // [변경 후 — 2026-12-04] JWT 없이 필수 쿼리 파라미터 userId로 오늘 동선을 확인한다.
    // 이 공개 조회 API는 전달된 사용자 ID의 동선을 반환하므로 운영 시 접근 범위를 별도로 관리해야 한다.
    // 내부 추천·분석 서비스는 HTTP/JWT 없이 getDayRoute(userId, date, placeIds)를 직접 호출한다.
    // [변경 전 — 2026-12-04] 오늘 방문할 장소 목록만 응답했다.
    // [변경 후 — 2026-12-04] 동일 주소에서 집 출발·장소 도착/출발·귀가 timeline과 시간 충돌 warnings도 반환한다.
    // [변경 전 — 2026-12-08] 쿼리 파라미터 userId로 누구의 동선이든 인증 없이 조회할 수 있었다(설계에 없던 공개 조회).
    // @GetMapping("/route/today")
    // public TodayRoute todayRoute(@RequestParam("userId") Long userId) {
    //     return routeService.getTodayRoute(userId);
    // }
    // [변경 후 — 2026-12-08] 로그인한 본인 동선만 조회한다.
    // placeIds를 주면 '오늘 동선 바꾸기'에서 고른 장소로 만든 동선을 미리 보여준다(저장하지 않음).
    // placeIds 생략 = 요일 기본값, placeIds= (빈 값) = 활동 장소 없이 집만.
    @GetMapping("/route/today")
    public TodayRoute todayRoute(@AuthenticationPrincipal Jwt jwt,
                                 @RequestParam(name = "placeIds", required = false) List<Long> placeIds) {
        // [2026-12-11] 동선 조회가 날짜를 받게 바뀌어 오늘 날짜를 넘긴다.
        return routeService.getDayRoute(LoginUser.userId(jwt), LocalDate.now(ZoneId.of("Asia/Seoul")), placeIds);
    }

    // [2026-12-08] '오늘 동선 바꾸기' 후보: 등록한 활동 장소 전부와 오늘 원래 가는 곳인지(scheduled).
    @GetMapping("/route/candidates")
    public List<RouteCandidate> routeCandidates(@AuthenticationPrincipal Jwt jwt) {
        return routeService.getRouteCandidates(LoginUser.userId(jwt), LocalDate.now(ZoneId.of("Asia/Seoul")));
    }

    // [변경 전 — 2026-11-28] @PostMapping("/info")
    @PostMapping("/signup")
    public ResponseEntity<PlaceResponse> insert(@AuthenticationPrincipal Jwt jwt, @RequestBody PlaceRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(placeService.insert(LoginUser.userId(jwt), jwt.getSubject(), request));
    }
}


