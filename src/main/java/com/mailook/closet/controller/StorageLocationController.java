package com.mailook.closet.controller;

import java.util.ArrayList;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import com.mailook.closet.dto.StorageRequest;
import com.mailook.closet.dto.StorageResponse;
import com.mailook.closet.entity.StorageLocation;
import com.mailook.closet.service.ClothesService;
import com.mailook.closet.service.StorageLocationService;
import com.mailook.global.security.LoginUser;

import lombok.RequiredArgsConstructor;

/** 옷장 보관 위치 API의 요청을 받고 처리 결과를 응답한다. */
@RestController
@RequestMapping("/api/storage-locations")
@RequiredArgsConstructor
public class StorageLocationController {
    private final StorageLocationService storageService;
    private final ClothesService clothesService; // 옷 벌 수는 옷 쪽이 센다.

    /** JWT의 userId를 사용해 로그인한 사용자의 활성 보관 위치를 조회한다. */
    @GetMapping
    public List<StorageResponse> getStorageLocations(
            @AuthenticationPrincipal Jwt jwt) {
        long ownerId = LoginUser.userId(jwt);
        List<StorageLocation> locations = storageService.findLocations(ownerId);
        List<StorageResponse> responses = new ArrayList<>(locations.size() + 1);
        responses.add(new StorageResponse(null, null, clothesService.countAtLocation(ownerId, null)));
        for (StorageLocation location : locations) {
            responses.add(new StorageResponse(location.getStorageLocationId(), location.getName(),
                    clothesService.countAtLocation(ownerId, location.getStorageLocationId())));
        }
        return responses;
    }

    /** 요청 본문의 이름으로 보관 위치를 등록하고, 위치 ID와 이름을 201 응답으로 반환한다. */
    @PostMapping
    public ResponseEntity<StorageResponse> createStorageLocation(
            @RequestBody StorageRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        StorageLocation location = storageService.create(LoginUser.userId(jwt), request.getName());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(new StorageResponse(location.getStorageLocationId(), location.getName(), 0));
    }

    /** 로그인한 사용자의 보관 위치 이름을 변경하고 위치 ID와 새 이름을 반환한다. */
    @PutMapping("/{storageLocationId}")
    public StorageResponse updateStorageLocation(
            @PathVariable("storageLocationId") long storageLocationId,
            @RequestBody StorageRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        long ownerId = LoginUser.userId(jwt);
        StorageLocation location = storageService.update(ownerId, storageLocationId, request.getName());
        long count = clothesService.countAtLocation(ownerId, storageLocationId);
        return new StorageResponse(location.getStorageLocationId(), location.getName(), count);
    }

    /** 보관 위치를 삭제하고 연결된 옷의 위치를 비운다. */
    @DeleteMapping("/{storageLocationId}")
    public ResponseEntity<Void> deleteStorageLocation(
            @PathVariable("storageLocationId") long storageLocationId,
            @AuthenticationPrincipal Jwt jwt) {
        storageService.delete(LoginUser.userId(jwt), storageLocationId);
        return ResponseEntity.noContent().build();
    }
}
