package com.mailook.place.service;

import com.mailook.global.enums.DayOfWeek;
import com.mailook.place.dao.PupdateDAO;
import com.mailook.place.dto.PupdateRequest;
import com.mailook.place.dto.PupdateResponse;
import com.mailook.place.entity.Pupdate;
import com.mailook.place.enums.PlaceType;
import com.mailook.place.enums.PlaceEnvironment;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.mailook.global.exception.BusinessException;
import com.mailook.global.exception.ErrorCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/** 장소·일정 설정 로직 — 2026-11-30 15:11 KST.
 * 3. 회원 확인 → 입력 검증 → 장소·요일 저장 → 갱신된 목록 응답을 한 트랜잭션에서 처리한다.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class PupdateService {
    private final PupdateDAO pupdateDAO;

    // 3-1. 화면이 넘긴 사용자 ID를 믿지 않고 JWT의 ID·이메일과 DB의 활성 회원을 대조한다.
    private void authenticate(Long userId, String email) {
        if (userId == null || userId <= 0 || email == null || pupdateDAO.lockActiveUser(userId, email) == null)
            throw new BusinessException(ErrorCode.UNAUTHORIZED, "다시 로그인해 주세요.", null);
    }

    @Transactional
    public List<PupdateResponse> list(Long userId, String email) {
        authenticate(userId, email);
        return responses(userId);
    }

    private List<PupdateResponse> responses(Long userId) {
        return pupdateDAO.selectMyPlaces(userId).stream().map(PupdateResponse::new).toList();
    }

    // 3-2. 수정·삭제 대상은 반드시 본인 소유이며 삭제되지 않은 장소여야 한다.
    private Pupdate ownedPlace(Long userId, Long placeId) {
        Pupdate place = pupdateDAO.selectOwnedPlace(userId, placeId);
        if (place == null) throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "장소를 찾을 수 없습니다.", null);
        return place;
    }

    @Transactional
    public List<PupdateResponse> save(Long userId, String email, Long placeId, PupdateRequest request) {
        authenticate(userId, email);
        Pupdate existing = placeId == null ? null : ownedPlace(userId, placeId);
        // 3-3. 신규는 ACTIVITY만 생성한다. 기존 HOME을 ACTIVITY로 변경할 수 없다.
        PlaceType type = existing == null ? PlaceType.ACTIVITY : existing.getPlaceType();
        List<DayOfWeek> days = validate(request, type);
        Pupdate place = toEntity(userId, placeId, type, request);
        // 3-4. places 저장 후 같은 place_id에 연결된 요일을 저장한다. 실패하면 모두 롤백한다.
        if (existing == null) {
            requireOne(pupdateDAO.insertPlace(place));
            if (place.getPlaceId() == null) throw new IllegalStateException("장소 생성 키가 없습니다.");
        } else {
            requireOne(pupdateDAO.updatePlace(place));
        }
        pupdateDAO.retireSchedules(place.getPlaceId());
        if (!days.isEmpty() && pupdateDAO.restoreSchedules(place.getPlaceId(), days) != days.size())
            throw new IllegalStateException("장소 요일 저장 건수가 일치하지 않습니다.");
        log.info("장소·일정 저장 완료 userId={} placeId={} type={}", userId, place.getPlaceId(), type);
        // 3-5. 새 장소를 포함한 전체 목록을 돌려주므로 저장 직후 왼쪽 목록을 갱신할 수 있다.
        return responses(userId);
    }

    @Transactional
    public void delete(Long userId, String email, Long placeId) {
        authenticate(userId, email);
        Pupdate place = ownedPlace(userId, placeId);
        // 3-6. UI에서 버튼을 숨겨도 직접 요청할 수 있으므로 서버에서도 HOME 삭제를 막는다.
        if (place.getPlaceType() == PlaceType.HOME) invalid("집은 삭제할 수 없어요.");
        pupdateDAO.retireSchedules(placeId);
        requireOne(pupdateDAO.deletePlace(userId, placeId));
        log.info("장소·일정 삭제 일시 기록 완료 userId={} placeId={}", userId, placeId);
    }

    private List<DayOfWeek> validate(PupdateRequest request, PlaceType type) {
        if (request == null || request.getPlaceType() != type) invalid("장소 유형은 변경할 수 없습니다. 신규는 활동 장소만 등록할 수 있습니다.");
        if (request.getName() == null || request.getName().isBlank() || request.getName().trim().length() > 30)
            invalid("장소 이름은 1~30자로 입력해 주세요.");
        if (request.getAddress() == null || request.getAddress().isBlank() || request.getAddress().trim().length() > 100)
            invalid("주소는 1~100자로 입력해 주세요.");
        if (!coordinate(request.getLatitude(), 90) || !coordinate(request.getLongitude(), 180))
            invalid("주소를 검색하고 위도·경도를 확인해 주세요.");
        if (request.getArriveTime() == null) invalid("도착 또는 들어오는 시간을 입력해 주세요.");
        if (type == PlaceType.HOME) {
            if (request.getDepartTime() == null) invalid("나가는 시간을 입력해 주세요.");
            // HOME에는 가는 요일·활동 환경이 없으므로 별도 검증이나 일정 등록을 하지 않는다.
            return List.of();
        }
        if (request.getLeaveTime() == null) invalid("떠나는 시간을 입력해 주세요.");
        if (request.getEnvironment() == null || (request.getEnvironment() != PlaceEnvironment.OUTDOOR && request.getIndoorTemp() == null))
            invalid("주로 머무는 곳과 실내 온도를 선택해 주세요.");
        if (request.getSchedules() == null || request.getSchedules().isEmpty() || request.getSchedules().size() > 7)
            invalid("가는 요일을 1개 이상 선택해 주세요.");
        List<DayOfWeek> days = new ArrayList<>();
        for (PupdateRequest.Schedule schedule : request.getSchedules()) {
            if (schedule == null || schedule.getDayOfWeek() == null || days.contains(schedule.getDayOfWeek()))
                invalid("가는 요일이 누락되거나 중복되었습니다.");
            days.add(schedule.getDayOfWeek());
        }
        return days;
    }

    private Pupdate toEntity(Long userId, Long placeId, PlaceType type, PupdateRequest request) {
        Pupdate place = new Pupdate();
        place.setUserId(userId);
        place.setPlaceId(placeId);
        place.setPlaceType(type);
        place.setName(request.getName().trim());
        place.setAddress(request.getAddress().trim());
        place.setLatitude(request.getLatitude().setScale(2, RoundingMode.HALF_UP));
        place.setLongitude(request.getLongitude().setScale(2, RoundingMode.HALF_UP));
        place.setArriveTime(request.getArriveTime());
        boolean home = type == PlaceType.HOME;
        place.setDepartTime(home ? request.getDepartTime() : null);
        place.setLeaveTime(home ? null : request.getLeaveTime());
        place.setEnvironment(home ? null : request.getEnvironment());
        place.setIndoorTemp(home || request.getEnvironment() == PlaceEnvironment.OUTDOOR ? null : request.getIndoorTemp());
        return place;
    }

    private boolean coordinate(BigDecimal value, int limit) {
        return value != null && value.abs().compareTo(BigDecimal.valueOf(limit)) <= 0;
    }

    private void requireOne(int count) {
        if (count != 1) throw new BusinessException(ErrorCode.CONFLICT, "장소 정보가 변경되었습니다. 다시 시도해 주세요.", null);
    }

    private void invalid(String message) {
        throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, message, null);
    }
}
