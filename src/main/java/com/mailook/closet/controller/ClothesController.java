package com.mailook.closet.controller;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.server.ResponseStatusException;

import com.mailook.closet.dto.ClothesCreateRequest;
import com.mailook.closet.dto.ClothesListItem;
import com.mailook.closet.dto.ClothesPieceCreateRequest;
import com.mailook.closet.dto.ClothesResponse;
import com.mailook.closet.dto.StorageUpdateRequest;
import com.mailook.closet.enums.ClothesCategory;
import com.mailook.closet.enums.StorageStatus;
import com.mailook.closet.service.ClothesService;
import com.mailook.global.exception.BusinessException;
import com.mailook.global.exception.ErrorCode;
import com.mailook.global.exception.GlobalExceptionHandler.ErrorResponse;
import lombok.extern.slf4j.Slf4j;

/** 옷장 API 요청을 받아 로그인한 사용자 기준으로 ClothesService를 호출한다. */
@Slf4j
@RestController
@RequestMapping("/api/clothes")
public class ClothesController {
    private final ClothesService clothesService;

    public ClothesController(ClothesService clothesService) {
        this.clothesService = clothesService;
    }

    // GET /api/clothes 요청을 받아 로그인한 사용자의 옷 목록을 조회한다.
    @GetMapping
    public Map<String, Object> getClothes(
            // 카테고리와 보관 상태는 선택 조건이다. 생략하면 해당 조건을 적용하지 않는다.
            @RequestParam(name = "category", required = false) ClothesCategory category,
            @RequestParam(name = "storageStatus", required = false) StorageStatus storageStatus,
            @AuthenticationPrincipal Jwt jwt) {
        List<ClothesListItem> clothes = clothesService.findAll(requireUserId(jwt), category, storageStatus);
        return successResponse(clothes);
    }

    // 로그인한 사용자가 소유한 옷의 상세 정보를 조회한다.
    @GetMapping("/{clothesId}")
    public Map<String, Object> getClothesDetail(
            @PathVariable("clothesId") long clothesId, @AuthenticationPrincipal Jwt jwt) {
        return successResponse(clothesService.findDetail(requireUserId(jwt), clothesId));
    }

    // 사진을 분류한다. clothesId가 없으면 등록 전 미리보기 결과만 반환한다.
    @PostMapping(path = "/classify", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Map<String, Object> classifyClothes(
            @RequestPart("image") MultipartFile image,
            @RequestParam(name = "clothesId", required = false) Long clothesId,
            @AuthenticationPrincipal Jwt jwt) {
        long userId = requireUserId(jwt);
        if (clothesId != null) {
            // 기존 옷 ID를 함께 보내면 재분류한 값을 해당 옷에 저장한다.
            return successResponse(clothesService.reclassifyClothes(userId, clothesId, image));
        }
        return successResponse(clothesService.classifyClothes(image));
    }

    // multipart의 data에 담긴 옷 정보와 브라우저 사진 키를 등록한다.
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<Map<String, Object>> createClothes(
            @RequestPart("data") ClothesCreateRequest request, @AuthenticationPrincipal Jwt jwt) {
        clothesService.createClothes(requireUserId(jwt), request);
        // 단건은 200, 여러 벌을 일괄 등록하면 201을 반환한다.
        HttpStatus status = request.getPieces() == null ? HttpStatus.OK : HttpStatus.CREATED;
        return ResponseEntity.status(status)
                .body(successResponse(new ClothesResponse("옷 등록 성공", null)));
    }

    // 재분류 충돌(409)과 AI 실패(502)는 상태 코드를 유지하고 공통 오류 형식으로 반환한다.
    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<ErrorResponse> handleStatusError(ResponseStatusException exception) {
        HttpStatusCode status = exception.getStatusCode();
        if (status.is5xxServerError()) {
            log.error("옷장 처리 중 서버 오류 발생: {}", status, exception);
        }
        String message = exception.getReason() == null ? ErrorCode.INTERNAL_SERVER_ERROR.getMessage()
                : exception.getReason();
        return ResponseEntity.status(status).body(new ErrorResponse(message));
    }

    // 잘못된 요청값, 누락된 multipart 항목, 읽을 수 없는 JSON은 공통 입력 오류로 응답한다.
    @ExceptionHandler({
            MethodArgumentTypeMismatchException.class,
            MissingServletRequestPartException.class,
            HttpMessageNotReadableException.class
    })
    public ResponseEntity<ErrorResponse> handleInvalidClothesRequest() {
        ErrorCode code = ErrorCode.INVALID_INPUT_VALUE;
        return ResponseEntity.status(code.getHttpStatus()).body(new ErrorResponse(code.getMessage()));
    }

    // 인증된 토큰에서 사용자 ID를 가져온다. ID가 없으면 전역 예외 처리기가 401을 반환한다.
    private long requireUserId(Jwt jwt) {
        if (jwt == null || !(jwt.getClaim("userId") instanceof Number userId)) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED, "다시 로그인해 주세요.", null);
        }
        return userId.longValue();
    }

    // 프런트엔드가 data에서 실제 결과를 꺼낼 수 있도록 성공 응답을 구성한다.
    private Map<String, Object> successResponse(Object data) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("success", true);
        body.put("data", data);
        body.put("error", null);
        return body;
    }

    // 옷 수정
    // @PutMapping("/{clothesId}")
    // public ResponseEntity<Void> updateClothes(@PathVariable("clothesId") Long clothesId) {
    //     // TODO: 수정 요청 DTO 정의 및 수정 서비스 연결
    //     return ResponseEntity.status(HttpStatus.NOT_IMPLEMENTED).build();
    // }

    // 옷 삭제
    // @DeleteMapping("/{clothesId}")
    // public ResponseEntity<Void> deleteClothes(@PathVariable("clothesId") Long clothesId) {
    //     // TODO: 삭제 서비스 연결
    //     return ResponseEntity.status(HttpStatus.NOT_IMPLEMENTED).build();
    // }

    // 요청 목록에 있는 보관 위치마다 원본 옷을 한 벌씩 복사한다.
    @PostMapping("/{clothesId}/copy")
    public ResponseEntity<Map<String, Object>> copyClothes(
            @PathVariable("clothesId") long clothesId,
            @RequestBody(required = false) List<ClothesPieceCreateRequest> pieces,
            @AuthenticationPrincipal Jwt jwt) {
        long userId = requireUserId(jwt);
        Long copiedClothesId = pieces == null
                ? clothesService.copyClothes(userId, clothesId)
                : clothesService.copyClothes(userId, clothesId, pieces);
        // 복사한 옷 중 첫 번째 벌의 ID를 반환한다.
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(successResponse(Map.of("clothesId", copiedClothesId)));
    }

    // 첨부 사진으로 재분류한다. 사진이 없으면 이전 방식으로 서버에 저장된 사진을 사용한다.
    @PostMapping("/{clothesId}/reclassify")
    public Map<String, Object> reclassifyClothes(
            @PathVariable("clothesId") long clothesId,
            @RequestPart(value = "image", required = false) MultipartFile image,
            @AuthenticationPrincipal Jwt jwt) {
        return successResponse(image == null
                ? clothesService.reclassifyClothes(requireUserId(jwt), clothesId)
                : clothesService.reclassifyClothes(requireUserId(jwt), clothesId, image));
    }

    // 옷 보관 정보 변경
    @PatchMapping("/{clothesId}/storage")
    public Map<String, Object> updateClothesStorage(
            @PathVariable("clothesId") long clothesId,
            @RequestBody StorageUpdateRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        return successResponse(clothesService.updateClothesStorage(requireUserId(jwt), clothesId,
                request.isLocationSpecified(), request.getStorageLocationId(), request.getStorageStatus()));
    }

    // 옷 태그 수정
    // @PutMapping("/{clothesId}/tags")
    // public ResponseEntity<Void> updateClothesTags(@PathVariable("clothesId") Long clothesId) {
    //     // TODO: 태그 요청 DTO 정의 및 수정 서비스 연결
    //     return ResponseEntity.status(HttpStatus.NOT_IMPLEMENTED).build();
    // }

}
