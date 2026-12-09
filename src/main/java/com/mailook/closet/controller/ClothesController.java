package com.mailook.closet.controller;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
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
import org.springframework.web.multipart.MultipartFile;

import com.mailook.closet.dto.ClothesClassification;
import com.mailook.closet.dto.ClothesCreateRequest;
import com.mailook.closet.dto.ClothesCopyRequest;
import com.mailook.closet.dto.ClothesPieceCreateRequest;
import com.mailook.closet.dto.ClothesDetailResponse;
import com.mailook.closet.dto.ClothesListItem;
import com.mailook.closet.dto.ClothesListResponse;
import com.mailook.closet.dto.ClothesUpdateRequest;
import com.mailook.closet.dto.ClothesPieceResponse;
import com.mailook.closet.dto.ClothesStatusRequest;
import com.mailook.closet.entity.Clothes;
import com.mailook.closet.entity.StorageLocation;
import com.mailook.closet.enums.ClothesCategory;
import com.mailook.closet.enums.Material;
import com.mailook.closet.enums.OccasionTag;
import com.mailook.closet.enums.SeasonUse;
import com.mailook.closet.enums.StorageStatus;
import com.mailook.closet.service.ClothesService;
import com.mailook.closet.service.StorageLocationService;
import com.mailook.global.dto.Pager;
import com.mailook.global.exception.BusinessException;
import com.mailook.global.security.LoginUser;
import com.mailook.global.exception.ErrorCode;

/** 옷장 API 요청을 받아 로그인한 사용자 기준으로 ClothesService를 호출한다. */
@RestController
@RequestMapping("/api/clothes")
public class ClothesController {
    // 한 줄에 5벌, 두 줄이 한 페이지다. 위쪽 "등록한 옷 N벌"은 size가 아니라 total이다.
    private static final int DEFAULT_PAGE_SIZE = 10;

    private final ClothesService clothesService;
    private final StorageLocationService storageService;

    public ClothesController(ClothesService clothesService, StorageLocationService storageService) {
        this.clothesService = clothesService;
        this.storageService = storageService;
    }

    // GET /api/clothes 요청을 받아 로그인한 사용자의 옷 목록을 페이지로 조회한다.
    @GetMapping
    public ClothesListResponse getClothes(
            // 카테고리와 보관 상태는 선택 조건이다. 생략하면 해당 조건을 적용하지 않는다.
            @RequestParam(name = "category", required = false) ClothesCategory category,
            @RequestParam(name = "storageStatus", required = false) StorageStatus storageStatus,
            @RequestParam(name = "page", defaultValue = "1") int page,
            @RequestParam(name = "size", defaultValue = "" + DEFAULT_PAGE_SIZE) int size,
            @AuthenticationPrincipal Jwt jwt) {
        long userId = LoginUser.userId(jwt);
        if (page < 1 || size < 1 || size > 50) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "페이지와 개수를 확인해 주세요.", null);
        }
        long total = clothesService.count(userId, category, storageStatus);
        if (total > Integer.MAX_VALUE) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "페이지와 개수를 확인해 주세요.", null);
        }
        Pager pager = new Pager(size, 5, (int) total, page);
        // 유저의 옷을 카테고리, page에 따라 가져온다.
        List<Clothes> clothes = clothesService.findAll(
                userId, category, storageStatus, pager.getRowsPerPage(), pager.getStartRowIndex());
        Map<Long, String> locationNames = new HashMap<>();
        for (StorageLocation location : storageService.findLocations(userId)) {
            locationNames.put(location.getStorageLocationId(), location.getName());
        }
        List<ClothesListItem> items = new ArrayList<>(clothes.size());
        for (Clothes item : clothes) {
            // 목록 imageUrl은 저장된 WebP의 공개 주소다. 썸네일 파일은 따로 두지 않는다.
            String imageUrl = clothesService.displayPhotoUrl(item);
            items.add(new ClothesListItem(
                    item.getClothesId(),
                    item.getName(),
                    item.getCategory(),
                    item.getClo(),
                    item.getSeasonUse(),
                    imageUrl,
                    item.getStorageStatus(),
                    locationNames.get(item.getStorageLocationId()),
                    item.getPieceCount() == null ? 1 : item.getPieceCount()));
        }
        return new ClothesListResponse(items, page, size, total);
    }

    // 로그인한 사용자가 소유한 옷의 상세 정보를 조회한다.
    @GetMapping("/{clothesId}")
    public ClothesDetailResponse getClothesDetail(
            @PathVariable("clothesId") long clothesId, @AuthenticationPrincipal Jwt jwt) {
        return toDetail(clothesService.findOwned(LoginUser.userId(jwt), clothesId));
    }

    // 사진을 분류해 미리보기 결과를 반환한다.
    @PostMapping(path = "/classify", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ClothesClassification classifyClothes(
            @RequestPart("image") MultipartFile image,
            @AuthenticationPrincipal Jwt jwt) {
        LoginUser.userId(jwt);
        return clothesService.classifyClothes(image);
    }

    // multipart의 data와 image를 함께 등록한다.
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<Void> createClothes(
            @RequestPart("data") ClothesCreateRequest request,
            @RequestPart("image") MultipartFile image,
            @AuthenticationPrincipal Jwt jwt) {
        long userId = LoginUser.userId(jwt);
        Clothes clothes = new Clothes();
        clothes.setUserId(userId);
        fillClothesInfo(clothes, request.getName(), request.getCategory(), request.getSubType(),
                request.getMaterial(), request.getClo(), request.getBreathability(),
                request.isNeckCover(), request.isLayerable(), request.getSeasonUse());
        clothes.setStorageLocationId(request.getStorageLocationId());
        clothes.setStorageStatus(request.getStorageStatus());
        clothes.setUserEdited(request.isUserEdited());
        clothesService.createClothes(userId, clothes, pieceLocations(request.getPieces()), request.getTags(), image);
        return ResponseEntity.status(HttpStatus.CREATED).build();
    }

    // 옷 수정. data는 항상 보내고, 사진을 바꿀 때만 image를 붙인다.
    @PutMapping(path = "/{clothesId}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ClothesDetailResponse updateClothes(
            @PathVariable("clothesId") long clothesId,
            @RequestPart("data") ClothesUpdateRequest request,
            @RequestPart(value = "image", required = false) MultipartFile image,
            @AuthenticationPrincipal Jwt jwt) {
        return toDetail(saveClothes(LoginUser.userId(jwt), clothesId, request, image));
    }

    // 옷 삭제
    @DeleteMapping("/{clothesId}")
    public ResponseEntity<Void> deleteClothes(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable("clothesId") Long clothesId) {
        clothesService.deleteClothes(LoginUser.userId(jwt), clothesId);
        return ResponseEntity.noContent().build();
    }

    // 같은 묶음에 벌을 추가한다. pieces는 필수다.
    @PostMapping("/{clothesId}/copy")
    public ResponseEntity<Map<String, Long>> copyClothes(
            @PathVariable("clothesId") long clothesId,
            @RequestBody ClothesCopyRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        long userId = LoginUser.userId(jwt);
        List<Long> locations = pieceLocations(request.getPieces());
        if (locations == null || locations.isEmpty()) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "추가할 옷의 보관 위치 목록을 보내 주세요.", null);
        }
        Long copiedClothesId = clothesService.copyClothes(userId, clothesId, locations);
        // 새 옷이 생성됐음을 201로 알리고, 본문에 새 옷 ID를 담는다.
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(Map.of("clothesId", copiedClothesId));
    }

    // 옷 한 벌의 보관 상태(꺼내 둠 / 보관 중)만 바꾼다. 옷장 카드 메뉴가 쓴다.
    // 보관 상태는 옷의 값이라 보관 위치와 묶지 않는다. 위치는 수정(PUT)에서만 바꾼다.
    @PatchMapping("/{clothesId}/status")
    public ClothesDetailResponse updateClothesStatus(
            @PathVariable("clothesId") long clothesId,
            @RequestBody ClothesStatusRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        if (request == null || request.getStorageStatus() == null) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "보관 상태를 보내 주세요.", null);
        }
        return toDetail(clothesService.updateStatus(LoginUser.userId(jwt), clothesId, request.getStorageStatus()));
    }

    private Clothes saveClothes(long userId, long clothesId, ClothesUpdateRequest request, MultipartFile image) {
        boolean hasClothesInfo = request.getName() != null || request.getCategory() != null
                || request.getSubType() != null || request.getMaterial() != null || request.getClo() != null
                || request.getBreathability() != null || request.getNeckCover() != null
                || request.getLayerable() != null || request.getSeasonUse() != null;
        if (request.getPhotoClassification() != null && (image == null || hasClothesInfo)) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "새 사진과 분류 결과를 함께 보내 주세요.", null);
        }
        Clothes changes = new Clothes();
        if (hasClothesInfo) {
            fillClothesInfo(changes, request.getName(), request.getCategory(), request.getSubType(),
                    request.getMaterial(), request.getClo(), request.getBreathability(),
                    request.getNeckCover(), request.getLayerable(), request.getSeasonUse());
        }
        changes.setStorageLocationId(request.getStorageLocationId());
        changes.setStorageStatus(request.getStorageStatus());
        // groupPieces: 같은 묶음의 다른 벌 위치. 벌마다 위치가 따로라 이 화면에서 한 벌씩 저장한다.
        return clothesService.updateClothes(userId, clothesId, changes, hasClothesInfo,
                request.getTags(), pieceLocations(request.getPieces()),
                request.getPhotoClassification(), image, request.getGroupPieces(), request.getRemovedPieceIds());
    }

    // 등록과 수정이 같은 기준으로 이름, 분류, 보온력, 통풍을 확인한다.
    private void fillClothesInfo(Clothes clothes, String rawName, ClothesCategory category, String rawSubType,
            Material material, BigDecimal clo, Integer breathability, Boolean neckCover, Boolean layerable,
            SeasonUse seasonUse) {
        String name = rawName == null ? "" : rawName.strip();
        String subType = rawSubType == null ? "" : rawSubType.strip();
        boolean carry = category == ClothesCategory.CARRY_ITEM;
        if (name.isEmpty() || name.length() > 50 || category == null || material == null
                || subType.length() > 30 || (!carry && subType.isEmpty())) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "옷 이름, 분류, 종류와 소재를 확인해 주세요.", null);
        }
        if (!carry && (clo == null || clo.signum() < 0 || clo.compareTo(new BigDecimal("9.99")) > 0
                || breathability == null || breathability < 1 || breathability > 3)) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "보온력과 통풍을 확인해 주세요.", null);
        }
        boolean upperBody = category == ClothesCategory.TOP || category == ClothesCategory.ONE_PIECE;
        clothes.setName(name);
        clothes.setCategory(category);
        clothes.setSubType(subType);
        clothes.setMaterial(material);
        clothes.setClo(carry ? null : clo);
        clothes.setBreathability(carry ? null : breathability);
        clothes.setNeckCover(upperBody && Boolean.TRUE.equals(neckCover));
        clothes.setLayerable(upperBody && Boolean.TRUE.equals(layerable));
        // 계절 용도는 액세서리·양말·신발만 저장한다. 값이 없으면 일반(NORMAL)으로 본다.
        boolean partial = category == ClothesCategory.ACCESSORY || category == ClothesCategory.SOCKS
                || category == ClothesCategory.SHOES;
        clothes.setSeasonUse(partial ? (seasonUse == null ? SeasonUse.NORMAL : seasonUse) : null);
    }

    private List<Long> pieceLocations(List<ClothesPieceCreateRequest> pieces) {
        if (pieces == null) {
            return null;
        }
        List<Long> locations = new ArrayList<>(pieces.size());
        for (ClothesPieceCreateRequest piece : pieces) {
            if (piece == null) {
                throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "보관 위치를 확인해 주세요.", null);
            }
            locations.add(piece.getStorageLocationId());
        }
        return locations;
    }

    private ClothesDetailResponse toDetail(Clothes clothes) {
        StorageLocation location = storageService.find(clothes.getUserId(), clothes.getStorageLocationId());
        List<OccasionTag> tags = clothesService.findTags(clothes);
        // 같은 묶음의 벌마다 보관 위치 이름을 붙인다.
        Map<Long, String> locationNames = new HashMap<>();
        for (StorageLocation each : storageService.findLocations(clothes.getUserId())) {
            locationNames.put(each.getStorageLocationId(), each.getName());
        }
        List<ClothesPieceResponse> pieces = new ArrayList<>();
        for (Clothes piece : clothesService.findGroupPieces(clothes.getUserId(), clothes.getClothesId())) {
            pieces.add(new ClothesPieceResponse(piece.getClothesId(), piece.getStorageLocationId(),
                    locationNames.get(piece.getStorageLocationId()), piece.getStorageStatus()));
        }
        return new ClothesDetailResponse(
                clothes.getClothesId(),
                clothes.getName(),
                clothes.getCategory(),
                clothes.getSubType(),
                clothes.getMaterial(),
                clothes.getClo(),
                clothes.isNeckCover(),
                clothes.isLayerable(),
                clothes.getSeasonUse(),
                clothes.getBreathability(),
                location == null ? null : location.getStorageLocationId(),
                location == null ? null : location.getName(),
                clothes.getStorageStatus(),
                // 상세 imageUrl도 같은 공개 주소다.
                clothesService.displayPhotoUrl(clothes),
                clothes.isUserEdited(),
                tags,
                pieces);
    }
}
