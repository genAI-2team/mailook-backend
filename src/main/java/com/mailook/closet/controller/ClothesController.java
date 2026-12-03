package com.mailook.closet.controller;

import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.server.ResponseStatusException;

import com.mailook.closet.dto.ClothesCreateRequest;
import com.mailook.closet.dto.ClothesCopyRequest;
import com.mailook.closet.dto.ClothesListItem;
import com.mailook.closet.dto.ClothesPhotoResponse;
import com.mailook.closet.dto.ClothesResponse;
import com.mailook.closet.dto.ClothesTagsRequest;
import com.mailook.closet.dto.ClothesUpdateRequest;
import com.mailook.closet.dto.ClosetResponse;
import com.mailook.closet.dto.StorageUpdateRequest;
import com.mailook.closet.enums.ClothesCategory;
import com.mailook.closet.enums.StorageStatus;
import com.mailook.closet.service.ClosetResponseFactory;
import com.mailook.closet.service.ClothesService;
import com.mailook.global.exception.BusinessException;
import com.mailook.global.exception.ErrorCode;
import com.mailook.global.exception.GlobalExceptionHandler;
import com.mailook.global.exception.GlobalExceptionHandler.ErrorResponse;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import lombok.extern.slf4j.Slf4j;

/** 옷장 API 요청을 받아 로그인한 사용자 기준으로 ClothesService를 호출한다. */
@Slf4j
@RestController
@RequestMapping("/api/clothes")
public class ClothesController {
    private final ClothesService clothesService;
    private final GlobalExceptionHandler globalExceptionHandler;
    private final ObjectMapper objectMapper;

    public ClothesController(ClothesService clothesService, GlobalExceptionHandler globalExceptionHandler,
            ObjectMapper objectMapper) {
        this.clothesService = clothesService;
        this.globalExceptionHandler = globalExceptionHandler;
        this.objectMapper = objectMapper;
    }

    // GET /api/clothes 요청을 받아 로그인한 사용자의 옷 목록을 조회한다.
    @GetMapping
    public ClosetResponse getClothes(
            // 카테고리와 보관 상태는 선택 조건이다. 생략하면 해당 조건을 적용하지 않는다.
            @RequestParam(name = "category", required = false) ClothesCategory category,
            @RequestParam(name = "storageStatus", required = false) StorageStatus storageStatus,
            @AuthenticationPrincipal Jwt jwt) {
        List<ClothesListItem> clothes = clothesService.findAll(requireUserId(jwt), category, storageStatus);
        return ClosetResponseFactory.success(clothes);
    }

    // 로그인한 사용자가 소유한 옷의 상세 정보를 조회한다.
    @GetMapping("/{clothesId}")
    public ClosetResponse getClothesDetail(
            @PathVariable("clothesId") long clothesId, @AuthenticationPrincipal Jwt jwt) {
        return ClosetResponseFactory.success(clothesService.findDetail(requireUserId(jwt), clothesId));
    }

    // 사진을 분류해 미리보기 결과를 반환한다.
    @PostMapping(path = "/classify", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ClosetResponse classifyClothes(
            @RequestPart("image") MultipartFile image,
            @AuthenticationPrincipal Jwt jwt) {
        requireUserId(jwt);
        return ClosetResponseFactory.success(clothesService.classifyClothes(image));
    }

    // multipart의 data와 image를 함께 등록한다.
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ClosetResponse> createClothes(
            @RequestPart("data") ClothesCreateRequest request,
            @RequestPart("image") MultipartFile image,
            @AuthenticationPrincipal Jwt jwt) {
        clothesService.createClothes(requireUserId(jwt), request, image);
        // 단건은 200, 여러 벌을 일괄 등록하면 201을 반환한다.
        HttpStatus status = request.getPieces() == null ? HttpStatus.OK : HttpStatus.CREATED;
        return ResponseEntity.status(status)
                .body(ClosetResponseFactory.success(new ClothesResponse("옷 등록 성공", null)));
    }

    @GetMapping("/{clothesId}/photo")
    public ResponseEntity<byte[]> getClothesPhoto(
            @PathVariable("clothesId") long clothesId, @AuthenticationPrincipal Jwt jwt) {
        ClothesPhotoResponse photo = clothesService.getPhoto(requireUserId(jwt), clothesId);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .contentType(photo.getContentType())
                .body(photo.getBytes());
    }

    // 재분류 충돌(409)과 AI 실패(502)는 상태 코드를 유지하고 공통 오류 형식으로 반환한다.
    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<ClosetResponse> handleStatusError(ResponseStatusException exception) {
        HttpStatusCode status = exception.getStatusCode();
        if (status.is5xxServerError()) {
            log.error("옷장 처리 중 서버 오류 발생: {}", status, exception);
        }
        String message = exception.getReason() == null ? ErrorCode.INTERNAL_SERVER_ERROR.getMessage()
                : exception.getReason();
        HttpStatus namedStatus = HttpStatus.resolve(status.value());
        String code = namedStatus == null ? "HTTP_" + status.value() : namedStatus.name();
        return ResponseEntity.status(status).body(ClosetResponseFactory.failure(code, message));
    }

    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<ClosetResponse> handleBusinessError(BusinessException exception) {
        ResponseEntity<ErrorResponse> response = globalExceptionHandler.handleBusinessException(exception);
        ErrorResponse error = response.getBody();
        String message = error == null ? exception.getMessage() : error.getMessage();
        return ResponseEntity.status(response.getStatusCode())
                .body(ClosetResponseFactory.failure(exception.getErrorCode().name(), message));
    }

    // 잘못된 요청값, 누락된 multipart 항목, 읽을 수 없는 JSON은 공통 입력 오류로 응답한다.
    @ExceptionHandler({
            MethodArgumentTypeMismatchException.class,
            MissingServletRequestPartException.class,
            HttpMessageNotReadableException.class
    })
    public ResponseEntity<ClosetResponse> handleInvalidClothesRequest() {
        return handleBusinessError(new BusinessException(ErrorCode.INVALID_INPUT_VALUE, null));
    }

    // 인증된 토큰에서 사용자 ID를 가져온다. ID가 없으면 전역 예외 처리기가 401을 반환한다.
    private long requireUserId(Jwt jwt) {
        if (jwt == null || !(jwt.getClaim("userId") instanceof Number userId)) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED, "다시 로그인해 주세요.", null);
        }
        return userId.longValue();
    }

    // 옷 수정
    @PutMapping(path = "/{clothesId}", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ClosetResponse updateClothes(
            @PathVariable("clothesId") long clothesId,
            @RequestBody JsonNode body,
            @AuthenticationPrincipal Jwt jwt) {
        ClothesUpdateRequest request = readUpdateRequest(body, ClothesUpdateRequest.class);
        return ClosetResponseFactory.success(clothesService.updateClothes(requireUserId(jwt), clothesId, request));
    }

    @PutMapping(path = "/{clothesId}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ClosetResponse updateClothesWithPhoto(
            @PathVariable("clothesId") long clothesId,
            @RequestPart("data") JsonNode body,
            @RequestPart("image") MultipartFile image,
            @AuthenticationPrincipal Jwt jwt) {
        ClothesUpdateRequest request = readUpdateRequest(body, ClothesUpdateRequest.class);
        return ClosetResponseFactory.success(clothesService.updateClothes(requireUserId(jwt), clothesId, request, image));
    }

    // 옷 삭제
    @DeleteMapping("/{clothesId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteClothes(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable("clothesId") Long clothesId) {
        clothesService.deleteClothes(requireUserId(jwt), clothesId);
    }

    // 주소의 clothesId에 해당하는 옷을 복사한다.
    @PostMapping("/{clothesId}/copy")
    public ResponseEntity<ClosetResponse> copyClothes(
            @PathVariable("clothesId") long clothesId,
            @RequestBody(required = false) ClothesCopyRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        long userId = requireUserId(jwt);
        Long copiedClothesId = request == null
                ? clothesService.copyClothes(userId, clothesId)
                : clothesService.copyClothes(userId, clothesId, request.getPieces());
        // 새 옷이 생성됐음을 201로 알리고, 응답의 data에 새 옷 ID를 담는다.
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ClosetResponseFactory.success(Map.of("clothesId", copiedClothesId)));
    }

    // 첨부 사진으로 재분류한다. 사진이 없으면 이전 방식으로 서버에 저장된 사진을 사용한다.
    @PostMapping("/{clothesId}/reclassify")
    public ClosetResponse reclassifyClothes(
            @PathVariable("clothesId") long clothesId,
            @RequestPart(value = "image", required = false) MultipartFile image,
            @AuthenticationPrincipal Jwt jwt) {
        return ClosetResponseFactory.success(image == null
                ? clothesService.reclassifyClothes(requireUserId(jwt), clothesId)
                : clothesService.reclassifyClothes(requireUserId(jwt), clothesId, image));
    }

    // 옷 보관 정보 변경
    @PatchMapping("/{clothesId}/storage")
    public ClosetResponse updateClothesStorage(
            @PathVariable("clothesId") long clothesId,
            @RequestBody JsonNode body,
            @AuthenticationPrincipal Jwt jwt) {
        StorageUpdateRequest request = readUpdateRequest(body, StorageUpdateRequest.class);
        return ClosetResponseFactory.success(clothesService.updateClothesStorage(requireUserId(jwt), clothesId,
                request.isLocationSpecified(), request.getStorageLocationId(), request.getStorageStatus()));
    }

    private <T extends StorageUpdateRequest> T readUpdateRequest(JsonNode body, Class<T> type) {
        if (!body.isObject()) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, null);
        }
        try {
            T request = objectMapper.treeToValue(body, type);
            clothesService.prepareStorageUpdate(request, body.has("storageLocationId"), body.has("storageStatus"));
            return request;
        } catch (JsonProcessingException exception) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, exception);
        }
    }

    // 옷 추천 태그를 교체한다. 기존 태그는 모두 삭제되고 새 태그로 교체된다.
    @PutMapping("/{clothesId}/tags")
    public ClosetResponse updateClothesTags(
            @PathVariable("clothesId") long clothesId,
            @RequestBody ClothesTagsRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        return ClosetResponseFactory.success(clothesService.replaceTags(requireUserId(jwt), clothesId, request.getTags()));
    }
}
