package com.mailook.recommend.service;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import lombok.AllArgsConstructor;
import lombok.Getter;

import com.mailook.ai.recommend.LlmRecommender;
import com.mailook.ai.recommend.dto.ItemRecommendation;
import com.mailook.ai.recommend.dto.ItemRecommendations;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.mailook.closet.entity.Clothes;
import com.mailook.closet.enums.ClothesCategory;
import com.mailook.closet.service.ClothesService;
import com.mailook.global.enums.Situation;
import com.mailook.global.exception.BusinessException;
import com.mailook.global.exception.ErrorCode;
import com.mailook.place.entity.TodayRoute;
import com.mailook.recommend.dto.MomentSeason;
import com.mailook.recommend.enums.SeasonGroup;
import com.mailook.recommend.dao.RecommendationDao;
import com.mailook.recommend.dto.BringItemData;
import com.mailook.recommend.dto.SelectedClothes;
import com.mailook.recommend.dto.SuggestedItems;
import com.mailook.weather.dto.OutdoorMoment;
import com.mailook.weather.entity.WeatherSnapshot;

@Service
public class BringItemService {

    private static final Logger log = LoggerFactory.getLogger(BringItemService.class);
    private final ObjectMapper objectMapper;

    // 호출부는 이 결과를 별도 필드로 사용한다. 실패해도 기존 옷 추천을 중단하지 않는다.
    public SuggestedItems recommendSuggestedItems(Long userId, BringItemData data) {
        try {
            ItemRecommendations result = objectMapper.readValue(recommendItems(userId, data),
                    ItemRecommendations.class);
            log.info("[아이템 추천] 검증 완료 userId={}, count={}, items={}",
                    userId, result.getItems().size(), result.getItems());
            return new SuggestedItems(List.copyOf(result.getItems()));
        } catch (JsonProcessingException | RuntimeException exception) {
            log.warn("선택형 아이템 추천 실패로 빈 제안 목록을 반환합니다. userId={}", userId, exception);
            return new SuggestedItems(List.of());
        }
    }

    /**
     * RecommendationService가 수집한 데이터를 받아 아이템 추천용으로 묶는다.
     * 후보 조회·중복 제외 후 LlmRecommender에 추천 판단을 맡길 때 사용한다.
     * route: 오늘 장소·일정 기반 동선
     * moments: 동선에서 만들어진 바깥 날씨 확인 시점
     * snapshots: 각 바깥 시점의 상세 날씨(강수 형태 포함)
     * seasons: 기존 코디 추천의 기준 시점별 계절 분류
     * situation: 사용자가 요청한 오늘 상황 또는 장소 환경으로 추론한 기본 상황
     * selectedWear: 옷 추천에서 입기로 확정한 옷 전체의 ID, 묶음 ID, 카테고리, 보온력.
     *               같은 옷이나 같은 묶음의 다른 벌을 아이템에서 중복 추천하지 않을 때 사용한다.
     */
    public BringItemData prepare(TodayRoute route, List<OutdoorMoment> moments,
            Map<Integer, WeatherSnapshot> snapshots, List<MomentSeason> seasons,
            Situation situation, List<SelectedClothes> selectedWear) {
        return new BringItemData(route, List.copyOf(moments), Map.copyOf(snapshots),
                List.copyOf(seasons), situation, List.copyOf(selectedWear));
    }

    // [2026-12-10] 입기로 한 옷과 같은 옷이거나 같은 묶음이면 분류와 상관없이 후보에서 뺀다(전: 아우터만 확인).
    // [2026-12-11] 분류와 세부 종류가 같은 물건도 뺀다(머플러를 두르는데 다른 머플러를 권하지 않게).
    // 세부 종류가 비어 있으면 같은 종류인지 알 수 없어 빼지 않는다.
    public boolean isDuplicate(Clothes candidate, BringItemData data) {
        Long groupId = candidate.getSameGroupId() == null
                ? candidate.getClothesId() : candidate.getSameGroupId();
        String subType = candidate.getSubType() == null ? "" : candidate.getSubType().strip();
        return data.getSelectedWear().stream().anyMatch(selected -> {
            Long selectedGroupId = selected.getSameGroupId() == null
                    ? selected.getClothesId() : selected.getSameGroupId();
            boolean sameKind = !subType.isEmpty() && selected.getCategory() == candidate.getCategory()
                    && selected.getSubType() != null && subType.equals(selected.getSubType().strip());
            return selected.getClothesId().equals(candidate.getClothesId())
                    || selectedGroupId.equals(groupId) || sameKind;
        });
    }

    // 받은 동선·날씨·계절·오늘 상황·선택된 상의와 아우터를 LLM 입력용 JSON 하나로 묶는다.
    public String toRecommendationJson(BringItemData data) {
        try {
            return objectMapper.writeValueAsString(data);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("아이템 추천 데이터를 JSON으로 변환하지 못했습니다.", exception);
        }
    }

    private final LlmRecommender llmRecommender;
    private final ClothesService clothesService;
    private final RecommendationDao recommendationDao;

    public BringItemService(ObjectMapper objectMapper,
            LlmRecommender llmRecommender, ClothesService clothesService, RecommendationDao recommendationDao) {
        this.objectMapper = objectMapper;
        this.llmRecommender = llmRecommender;
        this.clothesService = clothesService;
        this.recommendationDao = recommendationDao;
    }

    // 옷 추천 저장이 끝난 뒤 별도 트랜잭션으로 추가한다. 실패하면 아이템 추가분만 롤백한다.
    @Transactional
    public void saveSuggestedItems(Long userId, Long recommendationId, SuggestedItems suggestions) {
        if (suggestions.getSuggestedItems().isEmpty()) {
            log.info("[아이템 추천] 저장 생략 recommendationId={}, reason=빈 제안 목록", recommendationId);
            return;
        }
        if (recommendationDao.findByIdAndUserId(recommendationId, userId) == null) {
            throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, null);
        }
        for (ItemRecommendation item : suggestions.getSuggestedItems().stream().limit(2).toList()) {
            if (item == null || item.getClothesId() == null || item.getReason() == null
                    || item.getReason().isBlank() || item.getReason().length() > 120) {
                throw new IllegalArgumentException("아이템 추천 이유는 공백 포함 1~120자여야 합니다.");
            }
            // 동일 ID가 WEAR 또는 BRING으로 존재하면 SQL에서 건너뛰고 기존 역할·이유를 유지한다.
            int count = recommendationDao.insertSuggestedItem(userId, recommendationId,
                    item.getClothesId(), item.getReason());
            log.info("[아이템 추천] 저장 결과 recommendationId={}, clothesId={}, inserted={}, reason={}",
                    recommendationId, item.getClothesId(), count, item.getReason());
            if (count < 0 || count > 1) throw new IllegalStateException("아이템 추천을 저장하지 못했습니다.");
        }
    }

    // 준비된 맥락 JSON에 보유 후보를 합친다. 보관 여부·수량·어제 착용 여부로 제외하지 않는다.
    public String recommendItems(Long userId, BringItemData data) {
        SeasonGroup selectedSeason = data.getSeasons().isEmpty() ? null : data.getSeasons().getFirst().getSeasonGroup();
        List<Clothes> owned = clothesService.findAll(userId, null, null, Integer.MAX_VALUE, 0);
        List<Clothes> candidates = owned.stream()
                .filter(item -> item.getCategory() == ClothesCategory.CARRY_ITEM
                        || item.getCategory() == ClothesCategory.ACCESSORY
                        || item.getCategory() == ClothesCategory.OUTER)
                .filter(item -> !isDuplicate(item, data))
                .filter(item -> RuleRecommender.isSeasonAllowed(item, selectedSeason))
                // [2026-12-11] '집' 태그만 있는 물건은 집에서만 쓰는 것이라 챙겨 갈 후보에서 뺀다.
                .filter(item -> !RuleRecommender.isHomeOnly(clothesService.findTags(item)))
                .toList();
        log.info("[아이템 추천] 후보 수집 userId={}, ownedCount={}, candidateCount={}",
                userId, owned.size(), candidates.size());
        for (Clothes item : owned) {
            boolean categoryAllowed = item.getCategory() == ClothesCategory.CARRY_ITEM
                    || item.getCategory() == ClothesCategory.ACCESSORY || item.getCategory() == ClothesCategory.OUTER;
            log.info("[아이템 추천] 후보 판단 clothesId={}, name={}, category={}, result={}",
                    item.getClothesId(), item.getName(), item.getCategory(),
                    !categoryAllowed ? "제외: 추천 대상 카테고리 아님"
                            : isDuplicate(item, data) ? "제외: 입기로 한 옷과 같은 옷·묶음·종류"
                            : !RuleRecommender.isSeasonAllowed(item, selectedSeason)
                                    ? "제외: 추천 계절에 맞지 않는 계절 용도" : "LLM 후보 포함");
        }
        Map<Long, Clothes> byId = candidates.stream()
                .collect(Collectors.toMap(Clothes::getClothesId, item -> item));
        try {
            if (candidates.isEmpty()) {
                log.info("[아이템 추천] LLM 호출 생략 userId={}, reason=필터 후 후보 없음", userId);
                return objectMapper.writeValueAsString(new ItemRecommendations(List.of()));
            }
            var input = objectMapper.createObjectNode();
            JsonNode context = objectMapper.readTree(toRecommendationJson(data));
            replacePrecipitationCodes(context.path("snapshots"));
            input.set("context", context);
            input.set("candidates", objectMapper.valueToTree(candidates.stream()
                    .map(item -> new ItemCandidate(item.getClothesId(), item.getSameGroupId(), item.getName(),
                            item.getCategory(), item.getSubType(), item.getMaterial() == null
                                    ? null : item.getMaterial().name(), item.getClo()))
                    .toList()));
            ItemRecommendations result = llmRecommender.recommendItems(
                    objectMapper.writeValueAsString(input), response -> isValid(response, byId, selectedSeason));
            return objectMapper.writeValueAsString(result);
        } catch (JsonProcessingException | RuntimeException exception) {
            throw new BusinessException(ErrorCode.AI_WEATHER_RECOMMENDATION_FAILED, exception);
        }
    }

    // LLM 입력으로 JSON 직렬화된다.
    @Getter
    @AllArgsConstructor
    private static class ItemCandidate {
        private final Long clothesId;
        private final Long sameGroupId;
        private final String name;
        private final ClothesCategory category;
        private final String subType;
        private final String material;
        private final BigDecimal clo;
    }

    // 기상청 강수 형태 코드(PTY)를 이름으로 바꿔 LLM에 넘긴다. 코드표를 프롬프트에 두지 않는다.
    private void replacePrecipitationCodes(JsonNode snapshots) {
        snapshots.forEach(snapshot -> {
            if (snapshot instanceof ObjectNode node) {
                JsonNode code = node.remove("precipitationType");
                node.put("precipitation", precipitationName(code == null || code.isNull() ? null : code.asText()));
            }
        });
    }

    // 단기예보 0~4, 초단기 5~7. 값이 없거나 모르는 코드는 맑음으로 보지 않도록 '알 수 없음'이다.
    private static String precipitationName(String code) {
        if (code == null) return "알 수 없음";
        return switch (code) {
            case "0" -> "없음";
            case "1" -> "비";
            case "2" -> "비/눈";
            case "3" -> "눈";
            case "4" -> "소나기";
            case "5" -> "빗방울";
            case "6" -> "빗방울/눈날림";
            case "7" -> "눈날림";
            default -> "알 수 없음";
        };
    }

    private boolean isValid(ItemRecommendations result, Map<Long, Clothes> candidates, SeasonGroup selectedSeason) {
        if (result == null || result.getItems() == null || result.getItems().size() > 2) return false;
        Set<Long> groups = new java.util.HashSet<>();
        for (ItemRecommendation item : result.getItems()) {
            if (item == null || item.getClothesId() == null || !candidates.containsKey(item.getClothesId())
                    || item.getReason() == null || item.getReason().isBlank() || item.getReason().length() > 120) {
                return false;
            }
            if (!RuleRecommender.isSeasonAllowed(candidates.get(item.getClothesId()), selectedSeason)) return false;
            if (!groups.add(groupId(candidates.get(item.getClothesId())))) return false;
        }
        return true;
    }

    private Long groupId(Clothes clothes) {
        return clothes.getSameGroupId() == null ? clothes.getClothesId() : clothes.getSameGroupId();
    }
}
