package com.mailook.closet.service;

import com.mailook.closet.dto.ClosetErrorResponse;
import com.mailook.closet.dto.ClosetResponse;

/** 옷장과 보관 위치 API의 성공 및 실패 응답을 만든다. */
public final class ClosetResponseFactory {
    // 컨트롤러는 객체를 생성하지 않고 아래 static 메서드를 바로 호출한다.
    private ClosetResponseFactory() {
    }

    /** 성공 응답에는 조회하거나 저장한 데이터가 들어가고 오류는 비워 둔다. */
    public static ClosetResponse success(Object data) {
        boolean success = true;
        return new ClosetResponse(success, data, null);
    }

    /** 실패 응답에는 오류 코드와 메시지가 들어가고 데이터는 비워 둔다. */
    public static ClosetResponse failure(String code, String message) {
        boolean success = false;
        ClosetErrorResponse error = new ClosetErrorResponse(code, message);
        return new ClosetResponse(success, null, error);
    }
}
