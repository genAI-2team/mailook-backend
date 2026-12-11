// 2026-12-05 추가 - 로그인한 사용자의 착용 이미지 생성 요청을 받고 결과를 스트리밍합니다.
package com.mailook.closet.controller;

import java.io.IOException;
import java.io.PrintWriter;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;

import jakarta.servlet.http.HttpServletResponse;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.mailook.closet.dto.ReferencePhoto;
import com.mailook.closet.dto.TryOnRequest;
import com.mailook.closet.service.BodyPhotoService;
import com.mailook.global.exception.BusinessException;
import com.mailook.global.security.LoginUser;

import lombok.extern.slf4j.Slf4j;

@Slf4j
@RestController
@RequestMapping("/api/users/me/body-photo")
public class BodyPhotoController {
    // NDJSON은 JSON 객체를 한 줄에 하나씩 보내는 형식입니다.
    // 프런트는 연결이 끝나기 전에도 줄 단위로 진행 상태를 읽을 수 있습니다.
    private static final String NDJSON = "application/x-ndjson";

    private final BodyPhotoService service;

    public BodyPhotoController(BodyPhotoService service) {
        this.service = service;
    }

    @PostMapping(produces = NDJSON)
    public void generate(@AuthenticationPrincipal Jwt jwt, @RequestBody TryOnRequest request,
            HttpServletResponse response) throws IOException {
        // 응답을 보내기 전에 로그인 사용자와 입력 사진, 옷 소유권을 확인합니다.
        long userId = LoginUser.userId(jwt);
        List<ReferencePhoto> photos = service.loadReferences(userId, request.getImage(), request.getClothesIds());
        response.setContentType(NDJSON);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setHeader("Cache-Control", "no-store");
        // flush()로 버퍼에 쌓인 내용을 바로 보냅니다.
        PrintWriter writer = response.getWriter();
        writer.println("{\"type\":\"started\"}");
        writer.flush();
        try {
            // [2026-12-11] 사람이 아닌 전신 사진, 옷이 아닌 옷 사진이면 생성하지 않고 이유를 알린다.
            service.checkPhotos(photos);
            byte[] image = service.generateRender(photos, index -> {
                writer.println("{\"type\":\"partial\",\"index\":" + index + "}");
                // checkError()는 이 줄을 보내고 연결 오류가 있는지 확인합니다.
                if (writer.checkError()) {
                    throw new UncheckedIOException(new IOException("Client disconnected"));
                }
            });
            // 이미지 바이트를 JSON에 담을 수 있도록 Base64 문자열로 바꿉니다.
            String encodedImage = Base64.getEncoder().encodeToString(image);
            writer.println("{\"type\":\"completed\",\"image\":\"" + encodedImage + "\"}");
        } catch (BusinessException exception) {
            log.info("착용 이미지 생성 거절: {}", exception.getMessage());
            // 메시지는 서비스가 정한 문장이라 따옴표가 없다. 화면이 이 문장을 그대로 보여 준다.
            writer.println("{\"type\":\"error\",\"message\":\"" + exception.getMessage() + "\"}");
        } catch (RuntimeException | IOException exception) {
            log.warn("착용 이미지 생성 실패: {}", exception.getClass().getSimpleName());
            // 이미 응답을 보내기 시작했으므로 실패도 JSON 한 줄로 알립니다.
            writer.println("{\"type\":\"error\"}");
        }
        writer.flush();
    }
}
