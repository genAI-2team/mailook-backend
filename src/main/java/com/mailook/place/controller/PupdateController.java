package com.mailook.place.controller;

import com.mailook.place.dto.PupdateRequest;
import com.mailook.place.dto.PupdateResponse;
import com.mailook.place.service.PupdateService;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import com.mailook.global.security.LoginUser;
import lombok.RequiredArgsConstructor;

/** 장소·일정 설정 로직 — 2026-11-30 15:11 KST.
 * 2. Next.js 중계 → Spring Security JWT 검증 → Controller → Service → DAO → Mapper 순서로 실행한다.
 */
@RestController
@RequestMapping("/api/places")
@RequiredArgsConstructor
public class PupdateController {
    private final PupdateService pupdateService;

    // 2-1. 첫 화면에서 본인 장소·요일 목록을 요청한다. 서비스가 HOME 우선 목록을 반환한다.
    @GetMapping
    public List<PupdateResponse> list(@AuthenticationPrincipal Jwt jwt) {
        return pupdateService.list(LoginUser.userId(jwt), jwt.getSubject());
    }

    // 2-2. 활동 장소 추가 → 빈 양식 입력 → 저장. 기존 회원가입 /signup API와는 별도 경로다.
    @PostMapping
    public ResponseEntity<List<PupdateResponse>> create(@AuthenticationPrincipal Jwt jwt, @RequestBody PupdateRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(pupdateService.save(LoginUser.userId(jwt), jwt.getSubject(), null, request));
    }

    // 2-3. 목록에서 선택한 장소 ID로 수정한다. 사용자 소유권과 장소 유형은 서비스에서 검사한다.
    @PutMapping("/{placeId}")
    public List<PupdateResponse> update(@AuthenticationPrincipal Jwt jwt, @PathVariable Long placeId, @RequestBody PupdateRequest request) {
        return pupdateService.save(LoginUser.userId(jwt), jwt.getSubject(), placeId, request);
    }

    // 2-4. HOME은 거절하고 ACTIVITY의 장소·요일 삭제 일시만 기록한다.
    @DeleteMapping("/{placeId}")
    public ResponseEntity<Void> delete(@AuthenticationPrincipal Jwt jwt, @PathVariable Long placeId) {
        pupdateService.delete(LoginUser.userId(jwt), jwt.getSubject(), placeId);
        return ResponseEntity.noContent().build();
    }
}
