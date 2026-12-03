package com.mailook.ai.classify;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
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
import lombok.Getter;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;

/** 옷 사진을 AI에 보내고 등록·재분류에 사용할 결과를 돌려준다. */
@Component
@Slf4j
public class ClothesClassifier {
    // DB의 clo 컬럼(NUMERIC(3,2))에 저장할 수 있는 보온력 최댓값이다.
    private static final BigDecimal MAX_CLO = new BigDecimal("9.99");

    // 사진 분류 프롬프트와 결과 검증에서 같은 세부 종류 목록을 사용한다.
    private static final String OTHER_SUB_TYPE = "기타";
    private static final Map<ClothesCategory, List<String>> SUB_TYPES = Map.of(
            ClothesCategory.OUTER, List.of("코트", "패딩"),
            ClothesCategory.TOP, List.of("셔츠", "반팔"),
            ClothesCategory.BOTTOM, List.of("청바지", "슬랙스"),
            ClothesCategory.SHOES, List.of("운동화", "부츠"),
            ClothesCategory.ACCESSORY, List.of("목도리", "장갑"),
            ClothesCategory.CARRY_ITEM, List.of("우산", "손난로"));

    // LLM에 전달하는 시스템 프롬프트다. 응답 필드와 허용 범위를 지정한다.
    private static final String INSTRUCTIONS = """
                [분류 대상 판단 규칙]

                이미지에서 여러 벌의 옷이 비슷한 비중으로 나타나거나
                서로 겹쳐 있어 등록할 옷 한 벌을 명확하게 식별할 수 없는 경우,
                multipleItemsAmbiguous는 true로, classification은 null로 반환한다.
                이 경우 임의로 옷 한 벌을 선택하지 않는다.

                이미지에서 주요 분류 대상인 옷이나 소지품을 명확하게
                식별할 수 있는 경우, 배경에 있는 다른 옷은 무시한다.
                multipleItemsAmbiguous는 false로 반환하고,
                classification은 아래의 분류 규칙에 따라 작성한다.

                [분류 규칙]

                1. name
                분류 대상의 이름을 한국어로 50자 이내로 작성한다.

                2. category
                %s 중 하나를 선택하고, 해당 항목의 표기를 그대로 사용한다.

                3. subType
                선택한 category에 해당하는 아래의 세부 종류 중
                하나를 선택하고, 해당 항목의 표기를 그대로 사용한다.

                %s

                해당하는 세부 종류가 없으면 %s를 사용한다.

                4. material
                %s 중 하나를 선택하고, 해당 항목의 표기를 그대로 사용한다.
                소재를 명확하게 판단할 수 없거나 분류 대상이 소지품인
                경우에는 ETC를 사용한다.

                5. clo
                ISO 9920 기준을 참고하여 의류의 보온량을 추정한다.
                추정값은 0.00 이상 9.99 이하의 수치로 반환한다.
                category가 CARRY_ITEM인 경우에는 null을 반환한다.

                6. breathability
                의류의 통풍 정도를 1 이상 3 이하의 정수로 반환한다.
                - 1: 통풍 정도가 낮음
                - 2: 통풍 정도가 보통임
                - 3: 통풍 정도가 높음

                category가 CARRY_ITEM인 경우에는 null을 반환한다.

                7. neckCover
                category가 TOP이고 해당 의류가 목을 덮는 경우에만
                true를 반환한다.
                그 외의 모든 경우에는 false를 반환한다.
            """.formatted(
                    Arrays.toString(ClothesCategory.values()),
                    Arrays.stream(ClothesCategory.values())
                            .map(category -> category.name() + ": " + String.join(", ", subTypesFor(category)))
                            .collect(Collectors.joining("\n")),
                    OTHER_SUB_TYPE,
                    Arrays.toString(Material.values()));

    private final ChatClient chatClient;

    // AiConfig에 등록된 ChatClient 중 옷 분류용 설정을 주입받는다.
    public ClothesClassifier(@Qualifier("classifyChatClient") ChatClient chatClient) {
        this.chatClient = chatClient;
    }

    /** 사진을 AI로 분류한다. contentType은 image/jpeg 같은 사진 형식이다. */
    public ClothesClassification classify(MimeType contentType, byte[] image) {
        long startedAt = System.nanoTime();
        try {
            ByteArrayResource photo = new ByteArrayResource(image);
            PhotoResult photoResult = chatClient.prompt()
                    .system(INSTRUCTIONS)
                    .user(user -> user.text("첨부한 사진을 분류해 주세요.")
                            .media(contentType, photo))
                    .call()
                    .entity(PhotoResult.class);

            long responseAt = System.nanoTime();
            if (photoResult != null && Boolean.TRUE.equals(photoResult.getMultipleItemsAmbiguous())) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                        "사진에 옷이 여러 벌 있어 어떤 옷을 등록할지 판단하기 어려워요.\n"
                                + "등록할 옷 한 벌만 나오게 찍어 주거나 수기로 입력해주세요.");
            }
            ClothesClassification result = photoResult == null ? null : photoResult.getClassification();
            checkAndAdjust(result);
            log.info("옷 사진 분류 imageBytes={} aiCallAndMappingMs={} validationMs={}", image.length,
                    TimeUnit.NANOSECONDS.toMillis(responseAt - startedAt),
                    TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - responseAt));
            return result;
        } catch (ResponseStatusException exception) {
            throw exception;
        } catch (RuntimeException exception) {
            log.info("옷 사진 분류 실패 imageBytes={} elapsedMs={} exception={}", image.length,
                    TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedAt),
                    exception.getClass().getSimpleName());
            // 모델 호출, 응답 변환 또는 검증이 실패하면 API에서 502로 응답한다.
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "AI 옷 분류에 실패했습니다.", exception);
        }
    }

    @Getter
    @Setter
    public static class PhotoResult {
        private Boolean multipleItemsAmbiguous;
        private ClothesClassification classification;
    }

    public void checkAndAdjust(ClothesClassification result) {
        if (result == null || result.getCategory() == null || result.getMaterial() == null) {
            throw new IllegalStateException("AI 응답에 분류 또는 소재가 없습니다.");
        }
        String name = result.getName();
        if (name == null || name.isBlank() || name.length() > 50) {
            throw new IllegalStateException("AI가 반환한 옷 이름은 1~50자여야 합니다.");
        }

        ClothesCategory category = result.getCategory();
        String subType = result.getSubType();
        String normalizedSubType = subType == null ? OTHER_SUB_TYPE : subType.strip();
        result.setSubType(subTypesFor(category).contains(normalizedSubType) ? normalizedSubType : OTHER_SUB_TYPE);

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

    private static List<String> subTypesFor(ClothesCategory category) {
        return SUB_TYPES.getOrDefault(category, List.of());
    }
}
