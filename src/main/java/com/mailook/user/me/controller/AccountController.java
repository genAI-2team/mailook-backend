package com.mailook.user.me.controller;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import com.mailook.global.security.LoginUser;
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

    @PatchMapping("/nickname")
    public AccountResponse nickname(@AuthenticationPrincipal Jwt jwt, @RequestBody AccountRequest request) {
        return accountService.updateNickname(LoginUser.userId(jwt), request);
    }

    @PatchMapping("/password")
    public ResponseEntity<Void> password(@AuthenticationPrincipal Jwt jwt, @RequestBody AccountRequest request) {
        accountService.changePassword(LoginUser.userId(jwt), request);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping
    public AccountResponse withdraw(@AuthenticationPrincipal Jwt jwt) {
        return accountService.withdraw(LoginUser.userId(jwt));
    }
}
