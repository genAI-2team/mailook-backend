// 2026-12-05 추가 - OpenAI 이미지 편집 API로 AI 착용 이미지를 생성합니다.
package com.mailook.ai.tryon;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.function.IntConsumer;

import javax.imageio.ImageIO;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.MediaType;
import org.springframework.http.client.MultipartBodyBuilder;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;

import com.fasterxml.jackson.databind.JsonNode;

import com.mailook.closet.dto.ReferencePhoto;

@Component
public class TryOnImageGenerator {
    // 이미지 편집 요청에 사용할 HTTP 클라이언트와 모델 이름을 생성 시점에 설정합니다.
    private final WebClient client;
    private final String model;

    public TryOnImageGenerator(@Value("${spring.ai.openai.api-key}") String apiKey,
            @Value("${spring.ai.openai.base-url:https://api.openai.com}") String baseUrl,
            @Value("${mailook.try-on.model:gpt-image-2.6-flare}") String model) {
        this.model = model;
        client = WebClient.builder().baseUrl(baseUrl)
                // Spring 설정에서 주입받은 API 키를 Authorization 헤더에 넣습니다.
                .defaultHeaders(headers -> headers.setBearerAuth(apiKey))
                // 최종 이벤트에 Base64 이미지가 들어오므로 응답 디코딩 버퍼를 24MiB로 설정합니다.
                .codecs(config -> config.defaultCodecs().maxInMemorySize(24 * 1024 * 1024))
                .build();
    }

    /**
     * 전신 사진과 옷 사진으로 착용 이미지를 생성하고 최종 PNG 바이트를 반환합니다.
     *
     * @param photos 첫 번째는 전신 사진, 이후는 입힐 옷의 사진
     * @param onPartial 중간 이미지 이벤트가 올 때마다 해당 이미지의 순번을 받는 함수
     * @return 최종 이미지의 Base64 문자열을 디코딩한 PNG 바이트
     * @throws IOException GIF를 읽거나 변환할 수 없거나 스트림에서 유효한 완료 이미지를 받지 못한 경우
     */
    public byte[] generate(List<ReferencePhoto> photos, IntConsumer onPartial) throws IOException {
        // 모델과 편집 지시문은 텍스트 필드로, 참조 사진은 파일 필드로 담습니다.
        MultipartBodyBuilder form = new MultipartBodyBuilder();
        form.part("model", model);
        form.part("prompt", """
                첫 번째 전신 사진 속 사람에게 나머지 사진에 있는 옷을 입혀 주세요.
                얼굴, 자세, 체형, 배경은 그대로 두고 옷의 색과 무늬를 살려 자연스럽게 겹쳐 입혀 주세요.
                결과는 사진 한 장으로 만들어 주세요.
                """);
        // 응답을 스트리밍하도록 요청합니다.
        // [2026-12-10] 중간 이미지는 화면에서 쓰지 않아 0장으로 바꿈(전: 3장). 생성·수신 시간과 비용을 줄인다.
        form.part("stream", "true");
        form.part("partial_images", "0");
        form.part("output_format", "png");
        // 지시문의 '첫 번째 전신 사진'이 실제 첫 번째 파일과 일치하도록 목록 순서대로 첨부합니다.
        for (int index = 0; index < photos.size(); index++) {
            ReferencePhoto photo = photos.get(index);
            byte[] bytes = photo.getBytes();
            MediaType type = photo.getContentType();
            // GIF는 ImageIO로 한 장을 읽어 PNG로 인코딩합니다. 읽을 수 없으면 요청을 보내기 전에 실패합니다.
            if (MediaType.IMAGE_GIF.equals(type)) {
                BufferedImage image = ImageIO.read(new ByteArrayInputStream(bytes));
                if (image == null) throw new IOException("Invalid GIF");
                ByteArrayOutputStream output = new ByteArrayOutputStream();
                ImageIO.write(image, "png", output);
                bytes = output.toByteArray();
                type = MediaType.IMAGE_PNG;
            }
            // 실제로 전송할 미디어 타입에 맞춰 파일 확장자를 정합니다.
            String extension = switch (type.getSubtype()) {
                case "jpeg" -> "jpg";
                case "webp" -> "webp";
                default -> "png";
            };
            // 같은 image[] 필드 이름으로 사진을 하나씩 추가하고 파일명과 Content-Type을 붙입니다.
            form.part("image[]", new ByteArrayResource(bytes))
                    .filename("reference-" + index + "." + extension).contentType(type);
        }

        // 요청은 multipart/form-data로 보내고 응답은 서버 전송 이벤트(SSE)로 받습니다.
        return client.post().uri("/v1/images/edits").contentType(MediaType.MULTIPART_FORM_DATA)
                .accept(MediaType.TEXT_EVENT_STREAM).bodyValue(form.build()).retrieve()
                // SSE의 data를 JSON으로 읽고, 데이터가 없는 이벤트는 건너뜁니다.
                .bodyToFlux(new ParameterizedTypeReference<ServerSentEvent<JsonNode>>() {})
                .mapNotNull(ServerSentEvent::data)
                .doOnNext(event -> {
                    if ("image_edit.partial_image".equals(event.path("type").asText())) {
                        // 중간 이미지 자체는 반환하지 않고 진행 순번만 호출자에게 알립니다.
                        onPartial.accept(event.path("partial_image_index").asInt());
                    }
                })
                // 첫 완료 이벤트의 b64_json을 이미지 바이트로 변환하고 빈 결과는 제외합니다.
                .filter(event -> "image_edit.completed".equals(event.path("type").asText()))
                .next()
                .map(event -> Base64.getDecoder().decode(event.path("b64_json").asText()))
                .filter(bytes -> bytes.length > 0)
                // 동기 호출자가 최종 결과를 받을 때까지 최대 3분 기다립니다.
                // 제한 시간 전에 스트림이 끝났는데 결과가 비어 있으면 IOException을 던집니다.
                .blockOptional(Duration.ofMinutes(3))
                .orElseThrow(() -> new IOException("Image edit completed without an image"));
    }
}
