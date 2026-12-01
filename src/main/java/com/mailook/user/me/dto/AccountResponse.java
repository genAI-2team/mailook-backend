package com.mailook.user.me.dto;

import java.time.LocalDateTime;
import com.mailook.user.me.entity.Account;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;

@Getter
@Slf4j
public class AccountResponse {
    private final Long userId;
    private final String email;
    private final String nickname;
    private final String status;
    private final LocalDateTime withdrawnAt;

    public AccountResponse(Account account) {
        userId = account.getUserId();
        email = account.getEmail();
        nickname = account.getNickname();
        status = account.getStatus();
        withdrawnAt = account.getWithdrawnAt();
    }
}
