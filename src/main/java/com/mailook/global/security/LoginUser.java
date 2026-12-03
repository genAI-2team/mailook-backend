package com.mailook.global.security;

import org.springframework.security.oauth2.jwt.Jwt;

import com.mailook.global.exception.BusinessException;
import com.mailook.global.exception.ErrorCode;

// 로그인한 토큰에서 사용자 번호를 읽는다.
public final class LoginUser {

    private LoginUser() {
    }

    public static long userId(Jwt jwt) {
        if (jwt == null || !(jwt.getClaim("userId") instanceof Number userId) || userId.longValue() <= 0) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED, "다시 로그인해 주세요.", null);
        }
        return userId.longValue();
    }
}
