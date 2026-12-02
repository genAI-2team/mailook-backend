package com.mailook.closet.controller;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import com.mailook.closet.dto.StorageRequest;
import com.mailook.closet.dto.ClosetResponse;
import com.mailook.closet.dto.StorageResponse;
import com.mailook.closet.service.StorageLocationService;
import com.mailook.global.exception.BusinessException;
import com.mailook.global.exception.ErrorCode;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/** 옷장 보관 위치 API의 요청을 받고 처리 결과를 응답한다. */
@RestController
@RequestMapping("/api/storage-locations")
@RequiredArgsConstructor
@Slf4j
public class StorageLocationController {
    private final StorageLocationService storageService;

    /** JWT의 userId를 사용해 로그인한 사용자의 활성 보관 위치를 조회한다. */
    @GetMapping
    public ClosetResponse<List<StorageResponse>> getStorageLocations(
            @AuthenticationPrincipal(expression = "claims['userId']") Number userId) {
        return ClosetResponse.success(storageService.findAll(requireUserId(userId)));
    }

    /** 요청 본문의 이름으로 보관 위치를 등록하고, 위치 ID와 이름을 201 응답으로 반환한다. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ClosetResponse<StorageResponse> createStorageLocation(
            @RequestBody StorageRequest request,
            @AuthenticationPrincipal(expression = "claims['userId']") Number userId) {
        return ClosetResponse.success(storageService.create(requireUserId(userId), request.getName()));
    }

    /** 사용자 ID가 없으면 401 오류를 반환하고, 있으면 서비스에서 사용하는 long으로 변환한다. */
    private long requireUserId(Number userId) {
        if (userId == null) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED, "사용자 정보를 확인할 수 없습니다.", null);
        }
        return userId.longValue();
    }

    /** 로그인한 사용자의 보관 위치 이름을 변경하고 위치 ID와 새 이름을 반환한다. */
    @PutMapping("/{storageLocationId}")
    public ClosetResponse<StorageResponse> updateStorageLocation(
            @PathVariable("storageLocationId") long storageLocationId,
            @RequestBody StorageRequest request,
            @AuthenticationPrincipal(expression = "claims['userId']") Number userId) {
        return ClosetResponse.success(storageService.update(requireUserId(userId), storageLocationId, request.getName()));
    }

    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<ClosetResponse<Void>> handleBusinessError(BusinessException exception) {
        ErrorCode code = exception.getErrorCode();
        if (code.getHttpStatus().is5xxServerError()) {
            log.error("보관 위치 처리 중 서버 오류 발생: {}", code, exception);
        }
        return ResponseEntity.status(code.getHttpStatus())
                .body(ClosetResponse.failure(code.name(), exception.getMessage()));
    }

    // 메서드 호출 전에 발생하는 JSON·경로 변수 오류도 공통 입력 오류로 응답한다.
    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class})
    public ResponseEntity<ClosetResponse<Void>> handleInvalidRequest() {
        ErrorCode code = ErrorCode.INVALID_INPUT_VALUE;
        return ResponseEntity.status(code.getHttpStatus()).body(ClosetResponse.failure(code.name(), code.getMessage()));
    }

    /** 보관 위치를 삭제하고 연결된 옷의 위치를 지정 없음으로 변경한다. */
    @DeleteMapping("/{storageLocationId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteStorageLocation(
            @PathVariable("storageLocationId") long storageLocationId,
            @AuthenticationPrincipal(expression = "claims['userId']") Number userId) {
        storageService.delete(requireUserId(userId), storageLocationId);
    }
}
