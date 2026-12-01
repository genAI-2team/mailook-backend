package com.mailook.user.me.controller;

import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import com.mailook.user.me.dto.AccountRequest;
import com.mailook.user.me.dto.AccountResponse;
import com.mailook.user.me.service.AccountService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@RestController
@RequestMapping("/api/users/me")
@RequiredArgsConstructor
@Slf4j
public class AccountController {
    private final AccountService accountService;

    private Long userId(Jwt jwt) {
        Object id = jwt == null ? null : jwt.getClaim("userId");
        if (!(id instanceof Number number) || number.longValue() <= 0)
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "다시 로그인해 주세요.");
        return number.longValue();
    }

    @PatchMapping("/nickname")
    public AccountResponse nickname(@AuthenticationPrincipal Jwt jwt, @RequestBody AccountRequest request) {
        return accountService.updateNickname(userId(jwt), request);
    }

    @PatchMapping("/password")
    public ResponseEntity<Void> password(@AuthenticationPrincipal Jwt jwt, @RequestBody AccountRequest request) {
        accountService.changePassword(userId(jwt), request);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping
    public AccountResponse withdraw(@AuthenticationPrincipal Jwt jwt) {
        return accountService.withdraw(userId(jwt));
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<?> handle(ResponseStatusException error) {
        return ResponseEntity.status(error.getStatusCode()).body(Map.of("message", error.getReason()));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<?> unreadable() {
        return ResponseEntity.badRequest().body(Map.of("message", "요청 내용을 확인해 주세요."));
    }
}
