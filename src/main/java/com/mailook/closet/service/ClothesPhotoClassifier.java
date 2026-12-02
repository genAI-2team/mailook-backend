package com.mailook.closet.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Arrays;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.util.MimeType;
import org.springframework.web.server.ResponseStatusException;

import com.mailook.closet.dto.ClothesClassification;
import com.mailook.closet.enums.ClothesCategory;
import com.mailook.closet.enums.Material;
import lombok.extern.slf4j.Slf4j;

/** 옷 사진을 AI에 보내고 등록·재분류에 사용할 결과를 돌려준다. */
@Component
@Slf4j
public class ClothesPhotoClassifier {
    // DB의 clo 컬럼(NUMERIC(3,2))에 저장할 수 있는 보온력 최댓값이다.
    private static final BigDecimal MAX_CLO = new BigDecimal("9.99");

    // LLM에 전달하는 시스템 프롬프트다. 응답 필드와 허용 범위를 지정한다.
    private static final String INSTRUCTIONS = """
            사진에서 가장 중심에 있는 옷 또는 소지품 한 가지를 분류한다.
            name은 한국어 이름 50자 이내로 작성한다.
            category는 %s 중 하나를 표기 그대로 사용한다.
            subType은 선택한 category에 해당하는 아래 항목 중 하나를 표기 그대로 사용한다.
            %s
            맞는 세부 종류가 없으면 %s를 사용한다.
            material은 %s 중 하나를 표기 그대로 사용한다.
            소재가 불확실하거나 소지품이면 ETC를 사용한다.
            clo는 ISO 9920 기준 추정 보온량을 0.00부터 9.99 사이로 나타낸 값이다.
            breathability는 통풍 정도를 나타내며 1(낮음)부터 3(높음) 사이 정수다.
            CARRY_ITEM의 clo와 breathability는 null이다.
            neckCover는 목을 덮는 TOP일 때만 true다.
            """.formatted(
                    Arrays.toString(ClothesCategory.values()),
                    Arrays.stream(ClothesCategory.values())
                            .map(category -> category.name() + ": " + String.join(", ", category.getSubTypes()))
                            .collect(Collectors.joining("\n")),
                    ClothesCategory.OTHER_SUB_TYPE,
                    Arrays.toString(Material.values()));

    private final ChatClient chatClient;

    // AiConfig에 등록된 ChatClient 중 옷 분류용 설정을 주입받는다.
    public ClothesPhotoClassifier(@Qualifier("classifyChatClient") ChatClient chatClient) {
        this.chatClient = chatClient;
    }

    /** 사진을 AI로 분류한다. contentType은 image/jpeg 같은 사진 형식이다. */
    public ClothesClassification classify(MimeType contentType, byte[] image) {
        long startedAt = System.nanoTime();
        try {
            ByteArrayResource photo = new ByteArrayResource(image);
            // 사진을 보내고 AI 응답을 ClothesClassification 객체로 읽는다.
            ClothesClassification result = chatClient.prompt()
                    .system(INSTRUCTIONS)
                    .user(user -> user.text("첨부한 사진을 분류해 주세요.")
                            .media(contentType, photo))
                    .call()
                    .entity(ClothesClassification.class);

            long responseAt = System.nanoTime();
            checkAndAdjust(result);
            log.info("옷 사진 분류 imageBytes={} aiCallAndMappingMs={} validationMs={}", image.length,
                    TimeUnit.NANOSECONDS.toMillis(responseAt - startedAt),
                    TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - responseAt));
            return result;
        } catch (RuntimeException exception) {
            log.info("옷 사진 분류 실패 imageBytes={} elapsedMs={} exception={}", image.length,
                    TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedAt),
                    exception.getClass().getSimpleName());
            // 모델 호출, 응답 변환 또는 검증이 실패하면 API에서 502로 응답한다.
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "AI 옷 분류에 실패했습니다.", exception);
        }
    }

    private void checkAndAdjust(ClothesClassification result) {
        if (result == null || result.getCategory() == null || result.getMaterial() == null) {
            throw new IllegalStateException("AI 응답에 분류 또는 소재가 없습니다.");
        }
        String name = result.getName();
        if (name == null || name.isBlank() || name.length() > 50) {
            throw new IllegalStateException("AI가 반환한 옷 이름은 1~50자여야 합니다.");
        }

        ClothesCategory category = result.getCategory();
        result.setSubType(category.normalizeSubType(result.getSubType()));

        // 우산 같은 소지품은 보온력과 통풍 값을 비운다.
        if (category == ClothesCategory.CARRY_ITEM) {
            result.setClo(null);
            result.setBreathability(null);
            result.setNeckCover(false);
            return;
        }

        BigDecimal clo = result.getClo();
        if (clo == null || clo.signum() < 0 || clo.compareTo(MAX_CLO) > 0) {
            throw new IllegalStateException("AI가 반환한 보온력은 0.00~9.99여야 합니다.");
        }

        Integer breathability = result.getBreathability();
        if (breathability == null || breathability < 1 || breathability > 3) {
            throw new IllegalStateException("AI가 반환한 통풍 정도는 1~3이어야 합니다.");
        }

        // DB에 저장하는 보온력은 소수점 둘째 자리까지다.
        result.setClo(clo.setScale(2, RoundingMode.HALF_UP));
        if (category != ClothesCategory.TOP) {
            result.setNeckCover(false);
        }
    }
}
