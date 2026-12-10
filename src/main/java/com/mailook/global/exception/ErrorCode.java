package com.mailook.global.exception;

import org.springframework.http.HttpStatus;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum ErrorCode {

    // ※ 기본 오류
    INVALID_INPUT_VALUE(HttpStatus.BAD_REQUEST, "입력값이 올바르지 않습니다."),
    // 11월 27일 신규 메세지 추가
    UNAUTHORIZED(HttpStatus.UNAUTHORIZED, "미 가입회원입니다. 계정을 등록 하시기 바랍니다.."),
    ACCESS_DENIED(HttpStatus.FORBIDDEN, "접근 권한이 없습니다."),
    RESOURCE_NOT_FOUND(HttpStatus.NOT_FOUND, "요청한 리소스를 찾을 수 없습니다."),
    METHOD_NOT_ALLOWED(HttpStatus.METHOD_NOT_ALLOWED, "지원하지 않는 HTTP 메서드입니다."),
    INTERNAL_SERVER_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "서버 오류가 발생했습니다."),
    DATA_DELETE_FAILED(HttpStatus.INTERNAL_SERVER_ERROR, "저장된 내용 삭제에 실패했습니다."),
    DATA_UPDATE_FAILED(HttpStatus.INTERNAL_SERVER_ERROR, "기존 내용 수정에 실패했습니다."),

    // ※ 비즈니스 오류
    CLOTHES_NOT_FOUND(HttpStatus.NOT_FOUND, "의류를 찾을 수 없습니다."),
    CLOTHES_CREATE_FAILED(HttpStatus.INTERNAL_SERVER_ERROR, "옷 등록에 실패했습니다."),
    CLOTHES_LOAD_FAILED(HttpStatus.INTERNAL_SERVER_ERROR, "저장된 옷 데이터를 불러오지 못했습니다."),
    STORAGE_LOCATION_NOT_FOUND(HttpStatus.NOT_FOUND, "보관 위치를 찾을 수 없습니다."),
    WEAR_RECORD_NOT_FOUND(HttpStatus.NOT_FOUND, "착용 기록을 찾을 수 없습니다."),
    WEAR_RECORD_ALREADY_EXISTS(HttpStatus.CONFLICT, "해당 날짜의 착용 기록이 이미 존재합니다."),
    WEAR_RECORD_LOCKED(HttpStatus.CONFLICT, "피드백이 등록된 착용 기록은 변경할 수 없습니다."),
    FEEDBACK_ALREADY_EXISTS(HttpStatus.CONFLICT, "이 착용 기록에는 이미 피드백이 있습니다."),
    FEEDBACK_CLO_MISSING(HttpStatus.BAD_REQUEST, "입은 옷의 보온력이 없어 피드백을 저장할 수 없습니다."),
    PREFERENCE_SUMMARIZING(HttpStatus.CONFLICT, "체질을 정리하고 있어요"),

    PLACE_SCHEDULE_TIME_CONFLICT(HttpStatus.BAD_REQUEST, "도착 시간과 떠나는 시간이 같습니다."),
    PLACE_LOCATION_SAVE_FAILED(HttpStatus.INTERNAL_SERVER_ERROR, "위치 저장에 실패했습니다."),

    // 로그인 ID 혹은 PW가 올바르지 않을 때
    INVALID_LOGIN_CREDENTIALS(HttpStatus.UNAUTHORIZED, "이메일과 패스워드를 다시 확인해주세요."),
    USER_WITHDRAWN(HttpStatus.FORBIDDEN, "이미 탈퇴한 회원입니다."),
    USER_DORMANT(HttpStatus.FORBIDDEN, "휴면상태인 회원입니다."),
    // [변경 전 — 2026-11-27] 미가입 전용 오류 코드가 없었다.
    // [변경 후 — 2026-11-27] 이메일에 해당하는 회원이 없을 때 반환한다.
    USER_NOT_REGISTERED(HttpStatus.UNAUTHORIZED, "미 가입회원입니다. 계정을 등록 하시기 바랍니다."),

    // ※ AI 오류 모음
    // 예보 조회 범위 밖(발표일 전날보다 이른 날)이고 저장된 날씨도 없을 때
    WEATHER_UNAVAILABLE(HttpStatus.UNPROCESSABLE_ENTITY, "그날 날씨를 받을 수 없어요."),
    AI_WEATHER_RECOMMENDATION_FAILED(HttpStatus.BAD_GATEWAY, "AI가 날씨 정보와 추천을 생성하지 못했습니다."),
    CLOTHES_MULTIPLE_ITEMS(HttpStatus.UNPROCESSABLE_ENTITY, "사진에 옷이 여러 벌 있어 어떤 옷을 등록할지 판단하기 어려워요.\n등록할 옷 한 벌만 나오게 찍어 주거나 수기로 입력해주세요."),
    CLOTHES_CLASSIFY_FAILED(HttpStatus.BAD_GATEWAY, "AI 옷 분류에 실패했습니다."),
    DUPLICATE_EMAIL(HttpStatus.CONFLICT, "이미 사용 중인 이메일입니다."),
    CONFLICT(HttpStatus.CONFLICT, "요청이 현재 상태와 맞지 않습니다.");
    
    // AI 오류 모음 中 세부사항
        //생성한 추천 결과를 DB에 저장하지 못 함
    // AI_RECOMMENDATION_SAVE_FAILED(HttpStatus.INTERNAL_SERVER_ERROR, "추천 결과가 저장되지 않았습니다."), 
    //     // 옷 데이터가 하나도 저장되어 있지 않을 때 (AI가 추천할 수 없는 상황)
    // AI_INSUFFICIENT_CLOTHES(HttpStatus.UNPROCESSABLE_ENTITY, "저장된 옷이 없습니다."),
    //     // 추천은 되지만 저장된 옷 중 아주 딱 맞을 정도로 적절한 옷이 없을 때
    // AI_NO_MATCHING_CLOTHES(HttpStatus.UNPROCESSABLE_ENTITY, "오늘 기온에 맞는 적절한 옷이 없습니다.");

    private final HttpStatus httpStatus;
    private final String message;
}
