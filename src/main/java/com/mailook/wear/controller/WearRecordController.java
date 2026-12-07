package com.mailook.wear.controller;

import java.util.List;

import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.mailook.global.exception.ErrorCode;
import com.mailook.global.security.LoginUser;
import com.mailook.wear.service.WearRecordService;
import com.mailook.wear.dto.WearRecordResponse;
import com.mailook.wear.dto.WearRecordQueryResponse;
import com.mailook.wear.dto.WearRecordRequest;
import com.mailook.wear.dto.WearRecordSaveResponse;
import com.mailook.wear.dto.WearRecordTodayResponse;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;


@Slf4j
@RestController
@RequestMapping("/api/wear-records")
@RequiredArgsConstructor
public class WearRecordController {
    private final WearRecordService wearRecordService;

    // 기간은 서비스에서 결정하며, 로그인한 사용자의 기록만 조회한다.
    @GetMapping
    public ResponseEntity<WearRecordQueryResponse> getWearRecords(@AuthenticationPrincipal Jwt jwt) {
        long userId = LoginUser.userId(jwt);
        List<WearRecordResponse> records;

        try {
            records = wearRecordService.findHistory(userId);
        } catch (DataAccessException exception) {
            log.error("착용 기록 조회 실패 userId={}", userId, exception);

            // 착용 기록 조회에 실패하면 data에 null을 반환한다. (front에서 '기록 조회에 실패했습니다.'라고 띄울 목적)
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(new WearRecordQueryResponse(false, null,
                            new WearRecordQueryResponse.Error(
                                    ErrorCode.INTERNAL_SERVER_ERROR.name(), "기록 조회에 실패했습니다.")));
        }

        // 착용 기록이 없으면(조회 가능 목록이 0이면) data에 0을 반환한다.
        // front에서 '조회할 수 있는 기록이 없어요.'라고 띄울 때
        if (records.isEmpty()) {
            return ResponseEntity.ok(new WearRecordQueryResponse(true, 0, null));
        }

        // 착용 기록이 1 이상이면서 조회에도 성공했을 때, data에 DTO 목록을 반환한다.
        return ResponseEntity.ok(new WearRecordQueryResponse(true, records, null));
    }

    // 오늘 입은 옷을 직접 골라 기록한다(추천 없이). 하루 1개, 피드백 전이면 덮어쓴다.
    // 응답은 다른 저장 API(피드백 등)처럼 DTO 본문 그대로이고, 실패는 공통 예외 처리기가 { code, message }로 만든다.
    @PostMapping
    public WearRecordSaveResponse saveDirect(@AuthenticationPrincipal Jwt jwt,
                                             @RequestBody WearRecordRequest request) {
        return wearRecordService.saveDirect(LoginUser.userId(jwt), request);
    }

    // 오늘 착용 기록. 없으면 본문 없이 200이다.
    @GetMapping("/today")
    public WearRecordTodayResponse getToday(@AuthenticationPrincipal Jwt jwt) {
        return wearRecordService.findToday(LoginUser.userId(jwt));
    }

}


