package com.mailook.user.me.service;

import java.util.Objects;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import com.mailook.user.me.dao.AccountDAO;
import com.mailook.user.me.dto.AccountRequest;
import com.mailook.user.me.dto.AccountResponse;
import com.mailook.user.me.entity.Account;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Service
@RequiredArgsConstructor
@Slf4j
public class AccountService {
    private final AccountDAO accountDAO;
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();

    private Account activeAccount(Long userId) {
        Account account = accountDAO.selectForUpdate(userId);
        if (account == null || !"ACTIVE".equals(account.getStatus()))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "활동 중인 회원만 이용할 수 있습니다.");
        return account;
    }

    private void requireUpdated(int count) {
        if (count != 1)
            throw new ResponseStatusException(HttpStatus.CONFLICT, "회원 정보가 변경되었습니다. 다시 시도해 주세요.");
    }

    @Transactional
    public AccountResponse updateNickname(Long userId, AccountRequest request) {
        activeAccount(userId);
        String nickname = request.getNickname() == null ? "" : request.getNickname().trim();
        if (!nickname.matches("^[가-힣ㄱ-ㅎㅏ-ㅣA-Za-z0-9]{1,50}$"))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "닉네임은 한글·영문·숫자 50자 이내로 입력해 주세요.");
        requireUpdated(accountDAO.updateNickname(userId, nickname));
        log.info("계정 닉네임 변경 완료 userId={}", userId);
        return new AccountResponse(accountDAO.selectForUpdate(userId));
    }

    @Transactional
    public void changePassword(Long userId, AccountRequest request) {
        Account account = activeAccount(userId);
        if (request.getCurrentPassword() == null || !encoder.matches(request.getCurrentPassword(), account.getPassword())) {
            log.info("계정 비밀번호 변경 거절: 현재 비밀번호 불일치 userId={}", userId);
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "현재 비밀번호를 확인해 주세요.");
        }
        if (request.getNewPassword() == null || !request.getNewPassword().matches("^(?=[A-Za-z0-9]{2,20}$)(?=.*[0-9])[A-Za-z][A-Za-z0-9]*$"))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "새 비밀번호는 영문자로 시작하는 영문·숫자 조합 2~20자로 입력해 주세요.");
        if (!Objects.equals(request.getNewPassword(), request.getConfirmation()))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "새 비밀번호가 서로 일치하지 않습니다.");
        requireUpdated(accountDAO.updatePassword(userId, encoder.encode(request.getNewPassword())));
        log.info("계정 비밀번호 변경 완료 userId={}", userId);
    }

    @Transactional
    public AccountResponse withdraw(Long userId) {
        activeAccount(userId);
        requireUpdated(accountDAO.withdraw(userId));
        log.info("회원 탈퇴 완료 userId={}", userId);
        return new AccountResponse(accountDAO.selectForUpdate(userId));
    }
}
