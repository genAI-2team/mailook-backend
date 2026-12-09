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

import com.mailook.ai.recommend.LlmRecommender;
import com.mailook.ai.recommend.LlmRecommender.ItemRecommendation;
import com.mailook.ai.recommend.LlmRecommender.ItemRecommendations;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mailook.closet.entity.Clothes;
import com.mailook.closet.enums.ClothesCategory;
import com.mailook.closet.service.ClothesService;
import com.mailook.global.enums.Situation;
import com.mailook.global.exception.BusinessException;
import com.mailook.global.exception.ErrorCode;
import com.mailook.place.entity.TodayRoute;
import com.mailook.recommend.service.RuleRecommender.MomentSeason;
import com.mailook.recommend.service.RuleRecommender.SeasonGroup;
import com.mailook.recommend.dao.RecommendationDao;
import com.mailook.weather.dto.OutdoorMoment;
import com.mailook.weather.entity.WeatherSnapshot;

@Service
public class BringItemService {

    private static final Logger log = LoggerFactory.getLogger(BringItemService.class);
    private final ObjectMapper objectMapper;

    public record SelectedClothes(Long clothesId, Long sameGroupId, ClothesCategory category, BigDecimal clo) {
    }

    public record BringItemData(TodayRoute route, List<OutdoorMoment> moments,
            Map<Integer, WeatherSnapshot> snapshots, List<MomentSeason> seasons,
            Situation situation, List<SelectedClothes> selectedTopsAndOuters) {
    }

    // 사용자가 선택해서 챙길 제안 목록. 확정 후 기존 추천에 BRING으로 추가 저장한다.
    public record SuggestedItems(List<ItemRecommendation> suggestedItems, String message) {
        public SuggestedItems(List<ItemRecommendation> suggestedItems) {
            this(suggestedItems, suggestedItems.isEmpty() ? "추천할 수 있는 아이템이 없습니다." : null);
        }
    }

    // 호출부는 이 결과를 별도 필드로 사용한다. 실패해도 기존 옷 추천을 중단하지 않는다.
    public SuggestedItems recommendSuggestedItems(Long userId, BringItemData data) {
        try {
            ItemRecommendations result = objectMapper.readValue(recommendItems(userId, data),
                    ItemRecommendations.class);
            log.info("[아이템 추천] 검증 완료 userId={}, count={}, items={}",
                    userId, result.items().size(), result.items());
            return new SuggestedItems(List.copyOf(result.items()));
        } catch (JsonProcessingException | RuntimeException exception) {
            log.warn("선택형 아이템 추천 실패로 빈 제안 목록을 반환합니다. userId={}", userId, exception);
            return new SuggestedItems(List.of());
        }
    }

    /**
     * RecommendationService가 수집한 데이터를 받아 아이템 추천용으로 묶는다.
     * 후보 조회·중복 제외 후 LlmRecommender에 추천 판단을 맡길 때 사용한다.
     *
     * route: 오늘 장소·일정 기반 동선
     * moments: 동선에서 만들어진 바깥 날씨 확인 시점
     * snapshots: 각 바깥 시점의 상세 날씨(강수 형태 포함)
     * seasons: 기존 코디 추천의 기준 시점별 계절 분류
     * situation: 사용자가 요청한 오늘 상황 또는 장소 환경으로 추론한 기본 상황
     * selectedTopsAndOuters: 옷 추천에서 확정된 상의·아우터의 ID, 묶음 ID, 카테고리, 보온력.
     *                      같은 옷이나 같은 묶음의 다른 벌을 아이템에서 중복 추천하지 않을 때 사용한다.
     */
    public BringItemData prepare(TodayRoute route, List<OutdoorMoment> moments,
            Map<Integer, WeatherSnapshot> snapshots, List<MomentSeason> seasons,
            Situation situation, List<SelectedClothes> selectedTopsAndOuters) {
        return new BringItemData(route, List.copyOf(moments), Map.copyOf(snapshots),
                List.copyOf(seasons), situation, List.copyOf(selectedTopsAndOuters));
    }

    public boolean isDuplicate(Clothes candidate, BringItemData data) {
        if (candidate.getCategory() != ClothesCategory.OUTER) {
            return false;
        }
        Long groupId = candidate.getSameGroupId() == null
                ? candidate.getClothesId() : candidate.getSameGroupId();
        return data.selectedTopsAndOuters().stream().anyMatch(selected -> {
            Long selectedGroupId = selected.sameGroupId() == null
                    ? selected.clothesId() : selected.sameGroupId();
            return selected.clothesId().equals(candidate.getClothesId())
                    || selectedGroupId.equals(groupId);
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
        if (suggestions.suggestedItems().isEmpty()) {
            log.info("[아이템 추천] 저장 생략 recommendationId={}, reason=빈 제안 목록", recommendationId);
            return;
        }
        if (recommendationDao.findByIdAndUserId(recommendationId, userId) == null) {
            throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, null);
        }
        for (ItemRecommendation item : suggestions.suggestedItems().stream().limit(2).toList()) {
            if (item == null || item.clothesId() == null || item.reason() == null
                    || item.reason().isBlank() || item.reason().length() > 120) {
                throw new IllegalArgumentException("아이템 추천 이유는 공백 포함 1~120자여야 합니다.");
            }
            // 동일 ID가 WEAR 또는 BRING으로 존재하면 SQL에서 건너뛰고 기존 역할·이유를 유지한다.
            int count = recommendationDao.insertSuggestedItem(userId, recommendationId,
                    item.clothesId(), item.reason());
            log.info("[아이템 추천] 저장 결과 recommendationId={}, clothesId={}, inserted={}, reason={}",
                    recommendationId, item.clothesId(), count, item.reason());
            if (count < 0 || count > 1) throw new IllegalStateException("아이템 추천을 저장하지 못했습니다.");
        }
    }

    // 준비된 맥락 JSON에 보유 후보를 합친다. 보관 여부·수량·어제 착용 여부로 제외하지 않는다.
    public String recommendItems(Long userId, BringItemData data) {
        SeasonGroup selectedSeason = data.seasons().isEmpty() ? null : data.seasons().getFirst().seasonGroup();
        List<Clothes> owned = clothesService.findAll(userId, null, null, Integer.MAX_VALUE, 0);
        List<Clothes> candidates = owned.stream()
                .filter(item -> item.getCategory() == ClothesCategory.CARRY_ITEM
                        || item.getCategory() == ClothesCategory.ACCESSORY
                        || item.getCategory() == ClothesCategory.OUTER)
                .filter(item -> !isDuplicate(item, data))
                .filter(item -> RuleRecommender.isSeasonAllowed(item, selectedSeason))
                .toList();
        log.info("[아이템 추천] 후보 수집 userId={}, ownedCount={}, candidateCount={}",
                userId, owned.size(), candidates.size());
        for (Clothes item : owned) {
            boolean categoryAllowed = item.getCategory() == ClothesCategory.CARRY_ITEM
                    || item.getCategory() == ClothesCategory.ACCESSORY || item.getCategory() == ClothesCategory.OUTER;
            log.info("[아이템 추천] 후보 판단 clothesId={}, name={}, category={}, result={}",
                    item.getClothesId(), item.getName(), item.getCategory(),
                    !categoryAllowed ? "제외: 추천 대상 카테고리 아님"
                            : isDuplicate(item, data) ? "제외: 착용 아우터와 같은 옷 또는 묶음"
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
            input.set("context", objectMapper.readTree(toRecommendationJson(data)));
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

    private record ItemCandidate(Long clothesId, Long sameGroupId, String name, ClothesCategory category,
            String subType, String material, BigDecimal clo) {
    }

    private boolean isValid(ItemRecommendations result, Map<Long, Clothes> candidates, SeasonGroup selectedSeason) {
        if (result == null || result.items() == null || result.items().size() > 2) return false;
        Set<Long> groups = new java.util.HashSet<>();
        for (ItemRecommendation item : result.items()) {
            if (item == null || item.clothesId() == null || !candidates.containsKey(item.clothesId())
                    || item.reason() == null || item.reason().isBlank() || item.reason().length() > 120) {
                return false;
            }
            if (!RuleRecommender.isSeasonAllowed(candidates.get(item.clothesId()), selectedSeason)) return false;
            if (!groups.add(groupId(candidates.get(item.clothesId())))) return false;
        }
        return true;
    }

    private Long groupId(Clothes clothes) {
        return clothes.getSameGroupId() == null ? clothes.getClothesId() : clothes.getSameGroupId();
    }
}
