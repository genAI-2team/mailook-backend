package com.mailook.wear.controller;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.mailook.global.dto.Pager;
import com.mailook.global.exception.BusinessException;
import com.mailook.global.security.LoginUser;
import com.mailook.global.exception.ErrorCode;
import com.mailook.wear.dto.WearRecordClothesItem;
import com.mailook.wear.dto.WearRecordRequest;
import com.mailook.wear.dto.WearRecordListResponse;
import com.mailook.wear.dto.WearRecordResponse;
import com.mailook.wear.service.WearRecordService;
import com.mailook.wear.dto.WearRecordHistory;

import lombok.RequiredArgsConstructor;

/** 로그인한 사용자의 착용 기록 API다. */
@RestController
@RequestMapping("/api/wear-records")
@RequiredArgsConstructor
public class WearRecordController {
    private final WearRecordService wearRecordService;

    // 추천 조합 또는 직접 고른 옷으로 오늘의 착용 기록을 만든다.
    @PostMapping
    public ResponseEntity<Void> createWearRecord(@RequestBody WearRecordRequest request) {
        if (request.getRecommendationId() == null
                && (request.getClothesIds() == null || request.getClothesIds().isEmpty()
                    || request.getSituation() == null)) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "직접 고른 옷과 오늘 상황을 보내 주세요.", null);
        }
        // TODO: innerTopLevel·innerBottomLevel을 받아 하루 한 건을 저장하고, 없으면 NONE이다. 피드백이 있으면 변경을 막는다.
        return ResponseEntity.status(HttpStatus.NOT_IMPLEMENTED).build();
    }

    // 오늘 기록을 조회한다. 조회 결과가 없으면 null을 반환하는 경로다.
    @GetMapping("/today")
    public ResponseEntity<Void> getTodayWearRecord() {
        // TODO: 오늘 기록과 feedbackDone을 조회한다.
        return ResponseEntity.status(HttpStatus.NOT_IMPLEMENTED).build();
    }

    @DeleteMapping("/{wearRecordId}")
    public ResponseEntity<Void> deleteWearRecord(@PathVariable("wearRecordId") long wearRecordId) {
        // TODO: 소유권을 확인하고 피드백이 없는 기록만 삭제한다.
        return ResponseEntity.status(HttpStatus.NOT_IMPLEMENTED).build();
    }

    // from과 to는 YYYY-MM-DD 형식으로 받는다.
    @GetMapping
    public WearRecordListResponse getWearRecords(
            @RequestParam("from") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam("to") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(name = "page", defaultValue = "1") int page,
            @RequestParam(name = "size", defaultValue = "20") int size,
            @AuthenticationPrincipal Jwt jwt) {
        long user = LoginUser.userId(jwt);
        if (page < 1 || size < 1 || size > 50) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "페이지와 개수를 확인해 주세요.", null);
        }
        long total = wearRecordService.countHistory(user, from, to);
        if (total > Integer.MAX_VALUE) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "페이지와 개수를 확인해 주세요.", null);
        }
        Pager pager = new Pager(size, 5, (int) total, page);
        List<WearRecordResponse> responses = new ArrayList<>();
        for (WearRecordHistory history : wearRecordService.findHistory(
                user, from, to, pager.getRowsPerPage(), pager.getStartRowIndex())) {
            WearRecordResponse response = new WearRecordResponse();
            response.setWearRecordId(history.getWearRecordId());
            response.setRecommendationId(history.getRecommendationId());
            response.setWornDate(history.getWornDate());
            response.setFeedbackPreference(history.getFeedbackPreference());
            response.setFeedbackMemo(history.getFeedbackMemo());
            response.setFeelsLike(history.getFeelsLike());
            response.setInnerTopLevel(history.getInnerTopLevel());
            response.setInnerBottomLevel(history.getInnerBottomLevel());
            for (WearRecordHistory.WornClothes clothes : history.getClothes()) {
                WearRecordClothesItem item = new WearRecordClothesItem();
                item.setClothesId(clothes.getClothesId());
                item.setName(clothes.getName());
                if (clothes.getTags() != null) {
                    item.getTags().addAll(clothes.getTags());
                }
                response.getClothes().add(item);
            }
            responses.add(response);
        }
        return new WearRecordListResponse(responses, page, size, total);
    }
}
