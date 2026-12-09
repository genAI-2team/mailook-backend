package com.mailook.ai.classify;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.stereotype.Component;
import org.springframework.util.MimeType;
import com.mailook.global.exception.BusinessException;
import com.mailook.global.exception.ErrorCode;

import com.mailook.ai.classify.dto.PhotoResult;
import com.mailook.ai.classify.dto.SubType;
import com.mailook.closet.dto.ClothesClassification;
import com.mailook.closet.enums.ClothesCategory;
import com.mailook.closet.enums.Material;
import com.mailook.closet.enums.SeasonUse;
import lombok.extern.slf4j.Slf4j;

/** 옷 사진을 AI에 보내고 등록과 사진 교체에 사용할 결과를 돌려준다. */
@Component
@Slf4j
public class ClothesClassifier {
    // DB의 clo 컬럼(NUMERIC(3,2))에 저장할 수 있는 보온력 최댓값이다.
    private static final BigDecimal MAX_CLO = new BigDecimal("9.99");

    // 세부 종류 저장값과 AI 판단 기준. CARRY_ITEM은 목록이 없다.
    private static final Map<ClothesCategory, List<SubType>> SUB_TYPES = new EnumMap<>(ClothesCategory.class);
    private static final Map<Material, String> MATERIAL_GUIDE = new EnumMap<>(Material.class);

    static {
        SUB_TYPES.put(ClothesCategory.TOP, List.of(
                new SubType("티셔츠", "반팔·긴팔 티셔츠, 폴로셔츠. 맨투맨이나 셔츠, 블라우스는 제외"),
                new SubType("맨투맨/후드티", "맨투맨, 후드티, 스웻셔츠"),
                new SubType("셔츠/블라우스", "셔츠, 블라우스, 남방처럼 여밈이 있는 얇은 상의"),
                new SubType("니트/스웨터", "니트, 스웨터처럼 편물로 된 소매 있는 상의. 가디건과 베스트는 제외"),
                new SubType("베스트/조끼", "소매가 없는 상의. 니트 베스트, 패딩 조끼")));
        SUB_TYPES.put(ClothesCategory.OUTER, List.of(
                new SubType("재킷/블레이저", "재킷, 블레이저, 테일러드 재킷"),
                new SubType("코트", "코트, 트렌치코트. 패딩과 다운은 제외"),
                new SubType("패딩/다운", "패딩, 다운, 누빔으로 부푼 겉옷"),
                new SubType("가디건", "가디건처럼 여밈이 있는 니트 겉옷"),
                new SubType("집업/바람막이", "집업, 바람막이, 윈드브레이커")));
        SUB_TYPES.put(ClothesCategory.BOTTOM, List.of(
                new SubType("청바지/데님팬츠", "데님 긴바지와 데님 반바지"),
                new SubType("슬랙스/정장바지", "슬랙스, 정장바지"),
                new SubType("면바지/캐주얼팬츠", "데님이 아닌 면바지, 치노, 캐주얼 긴바지"),
                new SubType("트레이닝/조거팬츠", "트레이닝 팬츠, 조거팬츠"),
                new SubType("레깅스", "발이 없는 레깅스. 발까지 감싸면 양말·스타킹"),
                new SubType("반바지", "데님이 아닌 쇼츠"),
                new SubType("스커트/치마", "스커트, 치마. 멜빵이 있으면 멜빵바지/오버롤"),
                new SubType("멜빵바지/오버롤", "어깨끈만 있고 안에 상의를 입어야 하는 멜빵바지, 오버롤, 멜빵 치마")));
        SUB_TYPES.put(ClothesCategory.ONE_PIECE, List.of(
                new SubType("원피스/드레스", "상체까지 덮는 원피스, 드레스"),
                new SubType("점프수트", "상체까지 덮는 점프수트, 올인원")));
        SUB_TYPES.put(ClothesCategory.SOCKS, List.of(
                new SubType("양말", "양말, 니하이삭스. 신발과 함께 찍혀 있어도 양말"),
                new SubType("스타킹/타이즈", "발까지 감싸는 스타킹, 타이즈")));
        SUB_TYPES.put(ClothesCategory.SHOES, List.of(
                new SubType("스니커즈/운동화", "스니커즈, 운동화, 캔버스화"),
                new SubType("구두/로퍼", "구두, 로퍼, 플랫슈즈"),
                new SubType("부츠", "부츠, 앵클부츠, 워커"),
                new SubType("샌들/슬리퍼", "샌들, 슬리퍼, 뮬")));
        SUB_TYPES.put(ClothesCategory.ACCESSORY, List.of(
                new SubType("모자", "모자, 캡, 비니, 버킷햇"),
                new SubType("머플러/스카프", "머플러, 스카프, 목도리"),
                new SubType("벨트", "벨트"),
                new SubType("안경/선글라스", "안경, 선글라스"),
                new SubType("시계/주얼리", "시계, 목걸이, 귀걸이, 반지, 팔찌"),
                new SubType("장갑", "장갑")));

        MATERIAL_GUIDE.put(Material.COTTON_JERSEY, "매트하고 부드러운 저지 표면. 일반 티셔츠, 맨투맨");
        MATERIAL_GUIDE.put(Material.DENIM, "능직과 스티치가 보이는 두꺼운 데님");
        MATERIAL_GUIDE.put(Material.KNIT_WOOL, "루프가 보이는 편물. 니트, 울 스웨터");
        MATERIAL_GUIDE.put(Material.PADDED, "누빔으로 부풀어 오른 패딩, 다운");
        MATERIAL_GUIDE.put(Material.LEATHER_SUEDE, "매끄러운 가죽 광택 또는 짧은 기모의 스웨이드");
        MATERIAL_GUIDE.put(Material.FLEECE_FUR, "보슬한 플리스 또는 긴 털");
        MATERIAL_GUIDE.put(Material.CORDUROY_VELVET, "골이 있는 코듀로이 또는 짧은 파일의 벨벳");
        MATERIAL_GUIDE.put(Material.LINEN, "성글고 주름이 잘 가는 린넨 직물");
        MATERIAL_GUIDE.put(Material.WOVEN_NYLON, "매끈하고 가벼운 나일론 직물. 바람막이");
        MATERIAL_GUIDE.put(Material.CHIFFON_LACE, "비치거나 구멍이 있는 시폰, 레이스");
        MATERIAL_GUIDE.put(Material.TWEED, "색실이 섞여 거친 트위드");
        MATERIAL_GUIDE.put(Material.CANVAS, "성긴 평직의 캔버스. 운동화 갑피");
        MATERIAL_GUIDE.put(Material.MESH, "구멍이 뚫린 메쉬");
        MATERIAL_GUIDE.put(Material.RUBBER, "매끈한 고무. 장화, 슬리퍼");
        MATERIAL_GUIDE.put(Material.METAL, "금속 광택. 시계, 주얼리, 버클");
        MATERIAL_GUIDE.put(Material.PLASTIC, "플라스틱 광택. 안경테, 우산 손잡이");
        MATERIAL_GUIDE.put(Material.ETC, "위 질감으로 판단하기 어려움");
    }

    // LLM에 전달하는 시스템 프롬프트다. 응답 필드와 허용 범위를 지정한다.
    private static final String INSTRUCTIONS = """
            [분류 대상 판단 규칙]

            먼저 실제 옷, 신발 또는 등록 가능한 소지품이 사진의 주요 대상인지 확인한다.
            옷이 아닐 경우에는 옷이 아니기 떄문에 분류할 수 없다고 판단한다.
            그럴 경우 칸을 채우지 않는다.
            쇼핑몰 상품 화면은 실제 상품 사진이 주된 대상이면 분류할 수 있다.
            분류할 대상이 없으면 noClassifiableItem은 true, multipleItemsAmbiguous는 false,
            classification은 null로 반환한다. 분류할 대상이 있으면 noClassifiableItem은 false다.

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
            각 category에 들어가는 대상은 다음과 같다.
            - OUTER: 재킷, 코트, 패딩, 가디건, 집업처럼 가장 바깥에 입는 겉옷
            - TOP: 상의
            - BOTTOM: 하의
            - ONE_PIECE: 원피스, 점프수트처럼 상체와 하체를 함께 덮는 한 벌
            - SHOES: 신발
            - SOCKS: 양말, 스타킹, 타이즈처럼 발까지 감싸는 레그웨어
            - ACCESSORY: 모자, 머플러, 벨트, 안경, 시계·주얼리, 장갑
            - CARRY_ITEM: 우산, 손난로처럼 들고 다니는 소지품

            다음 경우는 아래 규칙을 따른다.
            - 발까지 감싸는 스타킹·타이즈·니하이삭스는 SOCKS, 발이 없는 레깅스는 BOTTOM이다.
            - 양말과 스타킹은 신발과 함께 찍혀 있어도 SOCKS다.
            - 어깨끈만 있고 안에 상의를 입어야 하는 멜빵바지·오버롤·멜빵 치마는 BOTTOM이다.
            - 상체까지 덮는 원피스와 점프수트는 ONE_PIECE다.
            - 소매가 없는 상의(니트 베스트, 패딩 조끼)는 TOP이다.
            - 데님 소재의 반바지는 청바지/데님팬츠로, 데님이 아닌 쇼츠는 반바지로 분류한다.

            3. subType
            선택한 category의 세부 종류 중 하나를 골라 저장값을 그대로 사용한다.
            각 세부 종류 뒤의 설명은 판단 기준이다.

            %s

            해당하는 세부 종류가 없으면 그 물건을 나타내는 짧은 한국어 이름을
            10자 이내로 직접 작성한다. 예: 한복, 판초
            category가 CARRY_ITEM이면 목록 없이 짧은 한국어 이름을
            10자 이내로 직접 작성한다. 예: 우산, 핫팩

            4. material
            원단 성분이 아니라 표면의 질감, 광택, 두께로 판단한다.
            아래 중 하나를 선택하고, 해당 항목의 표기를 그대로 사용한다.

            %s

            소재를 명확하게 판단할 수 없거나 category가 CARRY_ITEM이면 ETC를 사용한다.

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
            category가 TOP 또는 ONE_PIECE이고 목을 덮는 경우에만 true를 반환한다.
            그 외의 모든 경우에는 false를 반환한다.

            8. layerable
            category가 TOP 또는 ONE_PIECE이고, 소매가 없거나 끈으로 되어 있어
            안에 다른 상의를 받쳐 입을 수도 있는 경우에만 true를 반환한다.
            그 외의 모든 경우에는 false를 반환한다.

            9. seasonUse
            category가 ACCESSORY, SOCKS, SHOES일 때만 판단한다. WINTER, SUMMER, NORMAL 중 하나를 반환한다.
            - WINTER(방한용): 추위를 막으려고 쓰는 것. 예: 장갑, 울·니트 머플러, 비니·털모자·귀마개, 울·기모·수면 양말, 두꺼운 타이즈, 털·패딩 부츠
            - SUMMER(여름용): 더운 날에 쓰려고 만든 것. 예: 샌들·슬리퍼, 밀짚·라탄 모자, 페이크삭스·덧신, 메쉬 운동화, 쿨토시
            - NORMAL(일반): 계절을 크게 타지 않는 것. 예: 실크·면 스카프, 캡·버킷햇, 얇은 양말·스타킹, 운동화·구두, 벨트·안경·시계
            그 외 category는 null을 반환한다.
            """.formatted(
                    Arrays.toString(ClothesCategory.values()),
                    subTypeGuide(),
                    materialGuide());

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
            if (photoResult != null && Boolean.TRUE.equals(photoResult.getNoClassifiableItem())) {
                throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE,
                        "옷이나 소지품을 확인할 수 없어요. 등록할 물건이 잘 보이는 사진을 올려 주세요.", null);
            }
            if (photoResult != null && Boolean.TRUE.equals(photoResult.getMultipleItemsAmbiguous())) {
                throw new BusinessException(ErrorCode.CLOTHES_MULTIPLE_ITEMS, null);
            }
            ClothesClassification result = photoResult == null ? null : photoResult.getClassification();
            checkAndAdjust(result);
            log.info("옷 사진 분류 imageBytes={} aiCallAndMappingMs={} validationMs={}", image.length,
                    TimeUnit.NANOSECONDS.toMillis(responseAt - startedAt),
                    TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - responseAt));
            return result;
        } catch (BusinessException exception) {
            throw exception;
        } catch (RuntimeException exception) {
            log.info("옷 사진 분류 실패 imageBytes={} elapsedMs={} exception={}", image.length,
                    TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedAt),
                    exception.getClass().getSimpleName());
            // 모델 호출, 응답 변환 또는 검증이 실패하면 API에서 502로 응답한다.
            throw new BusinessException(ErrorCode.CLOTHES_CLASSIFY_FAILED, exception);
        }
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
        String subType = result.getSubType() == null ? "" : result.getSubType().strip();
        if (subType.length() > 30 || (category != ClothesCategory.CARRY_ITEM && subType.isEmpty())) {
            throw new IllegalStateException("AI가 반환한 세부 종류는 1~30자여야 합니다.");
        }
        result.setSubType(subType);
        boolean upperBody = category == ClothesCategory.TOP || category == ClothesCategory.ONE_PIECE;
        if (!upperBody) {
            result.setNeckCover(false);
            result.setLayerable(false);
        }
        // 계절 용도는 액세서리·양말·신발만 둔다. 답이 없으면 일반(NORMAL)으로 본다.
        boolean partial = category == ClothesCategory.ACCESSORY || category == ClothesCategory.SOCKS
                || category == ClothesCategory.SHOES;
        result.setSeasonUse(partial ? (result.getSeasonUse() == null ? SeasonUse.NORMAL : result.getSeasonUse()) : null);

        // 소지품은 보온력과 통풍 값을 적용하지 않는다.
        if (category == ClothesCategory.CARRY_ITEM) {
            result.setClo(null);
            result.setBreathability(null);
            result.setNeckCover(false);
            result.setLayerable(false);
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
    }

    // 프롬프트에 넣을 세부 종류. "TOP\n- 티셔츠: ..." 형태이고 소지품은 뺀다.
    private static String subTypeGuide() {
        StringBuilder guide = new StringBuilder();
        for (ClothesCategory category : ClothesCategory.values()) {
            List<SubType> subTypes = SUB_TYPES.get(category);
            if (subTypes == null || subTypes.isEmpty()) {
                continue;
            }
            guide.append(category.name()).append('\n');
            for (SubType subType : subTypes) {
                guide.append("- ").append(subType.getValue()).append(": ").append(subType.getGuide()).append('\n');
            }
            guide.append('\n');
        }
        return guide.toString().strip();
    }

    // 프롬프트에 넣을 소재. "- COTTON_JERSEY: ..." 형태다.
    private static String materialGuide() {
        StringBuilder guide = new StringBuilder();
        for (Material material : Material.values()) {
            guide.append("- ").append(material.name()).append(": ").append(MATERIAL_GUIDE.get(material)).append('\n');
        }
        return guide.toString().strip();
    }
}
