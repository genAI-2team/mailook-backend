package com.mailook.wear.controller;

import java.time.LocalDate;
import java.util.List;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import com.mailook.global.exception.BusinessException;
import com.mailook.global.exception.ErrorCode;

import com.mailook.wear.dto.WearRecordError;
import com.mailook.wear.dto.WearRecordRequest;
import com.mailook.wear.dto.WearRecordResponse;
import com.mailook.wear.dto.WearRecordResult;
import com.mailook.wear.service.WearRecordService;

import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/** 로그인한 사용자의 착용 기록 API다. */
@RestController
@RequestMapping("/api/wear-records")
@RequiredArgsConstructor
@Slf4j
public class WearRecordController {
    private final WearRecordService wearRecordService;

    // 추천 조합 또는 직접 고른 옷으로 오늘의 착용 기록을 만든다.
    @PostMapping
    @ResponseStatus(HttpStatus.NOT_IMPLEMENTED)
    public void createWearRecord(@RequestBody WearRecordRequest request) {
        if (request.getRecommendationId() == null
                && (request.getClothesIds() == null || request.getClothesIds().isEmpty()
                    || request.getSituation() == null)) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "직접 고른 옷과 오늘 상황을 보내 주세요.", null);
        }
        // TODO: 서비스에서 하루 한 건을 저장하고 피드백이 있으면 변경을 막는다.
    }

    // 오늘 기록을 조회한다. 조회 결과가 없으면 null을 반환하는 경로다.
    @GetMapping("/today")
    @ResponseStatus(HttpStatus.NOT_IMPLEMENTED)
    public void getTodayWearRecord() {
        // TODO: 오늘 기록과 feedbackDone을 조회한다.
    }

    @DeleteMapping("/{wearRecordId}")
    @ResponseStatus(HttpStatus.NOT_IMPLEMENTED)
    public void deleteWearRecord(@PathVariable("wearRecordId") long wearRecordId) {
        // TODO: 소유권을 확인하고 피드백이 없는 기록만 삭제한다.
    }

    // from과 to는 YYYY-MM-DD 형식으로 받는다.
    @GetMapping
    public WearRecordResult getWearRecords(
            @RequestParam("from") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam("to") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @AuthenticationPrincipal(expression = "claims['userId']") Number userId) {
        if (userId == null) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED, "로그인 정보를 확인할 수 없습니다.", null);
        }
        List<WearRecordResponse> records = wearRecordService.findHistory(userId.longValue(), from, to);
        return new WearRecordResult(true, records, null);
    }

    @ExceptionHandler({
            HttpMessageNotReadableException.class,
            MissingServletRequestParameterException.class,
            MethodArgumentTypeMismatchException.class
    })
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public WearRecordResult handleInvalidRequest() {
        ErrorCode code = ErrorCode.INVALID_INPUT_VALUE;
        return errorResponse(code, code.getMessage());
    }

    @ExceptionHandler(BusinessException.class)
    public WearRecordResult handleBusinessException(BusinessException exception, HttpServletResponse response) {
        ErrorCode code = exception.getErrorCode();
        if (code.getHttpStatus().is5xxServerError()) {
            log.error("착용 기록 처리 중 서버 오류 발생: {}", code.name(), exception);
        }
        response.setStatus(code.getHttpStatus().value());
        return errorResponse(code, exception.getMessage());
    }

    @ExceptionHandler(Exception.class)
    @ResponseStatus(HttpStatus.INTERNAL_SERVER_ERROR)
    public WearRecordResult handleUnexpectedException(Exception exception) {
        log.error("착용 기록 처리 중 예상하지 못한 오류 발생", exception);
        ErrorCode code = ErrorCode.INTERNAL_SERVER_ERROR;
        return errorResponse(code, code.getMessage());
    }

    private WearRecordResult errorResponse(ErrorCode code, String message) {
        WearRecordError error = new WearRecordError(code.name(), message);
        return new WearRecordResult(false, null, error);
    }
}
