package com.mailook.recommend.service;

import java.util.Comparator;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.springframework.stereotype.Component;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import com.mailook.ai.recommend.RecommendDecisionChat.TemperatureChoicePrompt;
import com.mailook.closet.dao.ClothesDao;
import com.mailook.closet.dao.ClothesDao.ClothesQuantity;
import com.mailook.closet.entity.Clothes;
import com.mailook.closet.enums.ClothesCategory;
import com.mailook.closet.enums.OccasionTag;
import com.mailook.closet.enums.SeasonUse;
import com.mailook.closet.enums.StorageStatus;
import com.mailook.feedback.entity.Feedback;
import com.mailook.place.entity.TodayRoute;
import com.mailook.preference.entity.Preference;
import com.mailook.preference.entity.PreferenceHistory;
import com.mailook.preference.entity.PreferenceTrait;
import com.mailook.user.entity.UserSetting;
import com.mailook.warmth.dto.WarmthResult;
import com.mailook.wear.dto.WearRecordClothesItem;
import com.mailook.wear.dto.WearRecordResponse;
import com.mailook.weather.dto.OutdoorMoment;
import com.mailook.weather.entity.WeatherSnapshot;

@Component
public class RuleRecommender {

        // 계절 그룹을 나누는 사용자 별 체감온도 기준값 (20도)
        private static final double SEASON_THRESHOLD = 20.0;

        private final ClothesDao clothesDao;
        private final ObjectMapper objectMapper;

        public RuleRecommender(ClothesDao clothesDao, ObjectMapper objectMapper) {
                this.clothesDao = clothesDao;
                this.objectMapper = objectMapper;
        }

        public enum SeasonGroup {
                SPRING_SUMMER,
                AUTUMN_WINTER
        }

        // #1 옷 추천에 사용할 지점 선택

        // 전달받은 사용자가 느끼는 체감온도로 계절 그룹(가을,겨울 / 봄,여름)을 구분한다.
        public SeasonGroup classifySeason(double feelsLike) {
                return feelsLike >= SEASON_THRESHOLD
                                ? SeasonGroup.SPRING_SUMMER
                                : SeasonGroup.AUTUMN_WINTER;
        }

        // 출발지와 모든 목적지의 날씨에서 추천 기준이 될 시점을 고른다.
        public TemperatureSelection selectTemperature(List<OutdoorMoment> moments) {
                // 전체 시점에서 가장 추운 쪽과 가장 더운 쪽을 찾는다. 온도가 같으면 앞선 시점을 유지한다.
                OutdoorMoment coldest = moments.getFirst();
                OutdoorMoment hottest = moments.getFirst();
                for (OutdoorMoment moment : moments) {
                        if (moment.getFeelsLike() < coldest.getFeelsLike())
                                coldest = moment;
                        if (moment.getFeelsLike() > hottest.getFeelsLike())
                                hottest = moment;
                }

                // 기준을 정하는 시점 (2) -> 기준이 될 수 있는 시점이 둘 이상이라면
                // 20도 미만과 이상이 함께 있으면 임의로 한쪽을 고르지 않고 양쪽을 LLM 후보로 남긴다.
                if (coldest.getFeelsLike() < SEASON_THRESHOLD
                                && hottest.getFeelsLike() >= SEASON_THRESHOLD) {
                        return new TemperatureSelection(List.of(coldest, hottest), true);
                }

                // 기준을 정하는 시점 (1) -> 기준이 되는 시점을 딱 하나 정할 수 있다면
                // 모두 체감온도 20도 이상이라면 가장 더운 쪽, 모두 20도 미만이라면 가장 추운 쪽을 선택한다.
                OutdoorMoment selected = hottest.getFeelsLike() >= SEASON_THRESHOLD
                                ? hottest
                                : coldest;
                return new TemperatureSelection(List.of(selected), false);
        }

        public enum TemperatureChoice {
                COLD,
                HOT
        }

        // 추천 기준이 정해지면 전체 동선에서 선택한 시점 하나를 담는다.
        // 20도 미만과 이상인 시점이 함께 있으면, 가장 추운 시점과 가장 더운 시점을 LLM 후보로 담는다.
        public record TemperatureSelection(List<OutdoorMoment> candidates, boolean requiresLlmChoice) {
        }

        // #2 계절에 따른 날씨 추천 고려 요소

        // 출발지·목적지의 체감온도로 판단한 계절 그룹(봄·여름 또는 가을·겨울)을 시점별로 저장한다.
        public record MomentSeason(int seq, SeasonGroup seasonGroup) {
        }

        // 출발지·목적지 계절 그룹에 따라 추천에 고려할 날씨 요소(풍속/습도와 햇빛)을 저장한다.
        // 가을과 겨울에는 추천을 할 때 풍속만 고려한다./여름과 봄에는 습도와 햇빛만 고려한다.
        public record MomentWeatherFactors(int seq, boolean considerWind,
                        boolean considerHumidity, boolean considerSunlight) {
        }

        private TemperatureSelection resolveTemperatureSelection(TemperatureSelection temperatureSelection,
                        TemperatureChoice temperatureChoice, WarmthResult warmth) {
                if (temperatureChoice != null) {
                        OutdoorMoment selected = switch (temperatureChoice) {
                                case COLD -> temperatureSelection.candidates().stream()
                                                .min(Comparator.comparingDouble(OutdoorMoment::getFeelsLike))
                                                .orElseThrow();
                                case HOT -> temperatureSelection.candidates().stream()
                                                .max(Comparator.comparingDouble(OutdoorMoment::getFeelsLike))
                                                .orElseThrow();
                        };
                        temperatureSelection = new TemperatureSelection(List.of(selected), false);
                }
                // 추천 기준이 정해졌으므로, 이 시점을 기준으로 아래의 계절·날씨 요소 판단을 이어간다.
                if (!temperatureSelection.candidates().isEmpty() && warmth.getMoments() != null) {
                        int selectedSeq = temperatureSelection.candidates().getFirst().getSeq();
                        warmth.getMoments().forEach(item -> item.setDeciding(item.getSeq() == selectedSeq));
                }
                return temperatureSelection;
        }

        private List<MomentSeason> buildMomentSeasons(TemperatureSelection temperatureSelection) {
                // 시점별 체감온도 20도 이상은 봄·여름, 미만은 가을·겨울로 구분한다.
                List<MomentSeason> momentSeasons = temperatureSelection.candidates().stream()
                                // 각 시점을 순회하며 원래 순번과 체감온도로 판단한 계절 그룹을 하나의 결과로 만든다.
                                .map(moment -> new MomentSeason(
                                                moment.getSeq(), classifySeason(moment.getFeelsLike())))
                                // 모든 시점의 판단 결과를 원래 순서대로 목록에 담는다.
                                .toList();
                return momentSeasons;
        }

        private List<MomentWeatherFactors> buildMomentWeatherFactors(List<MomentSeason> momentSeasons) {
                // 시점별 계절 그룹에 따라 LLM 추천에서 고려할 날씨 요소를 정한다.
                List<MomentWeatherFactors> momentWeatherFactors = momentSeasons.stream()
                                .map(season -> switch (season.seasonGroup()) {
                                        // 가을·겨울에는 풍속만 고려한다.
                                        case AUTUMN_WINTER -> new MomentWeatherFactors(
                                                        season.seq(), true, false, false);
                                        // 봄·여름에는 습도와 햇빛만 고려한다.
                                        case SPRING_SUMMER -> new MomentWeatherFactors(
                                                        season.seq(), false, true, true);
                                })
                                .toList();
                return momentWeatherFactors;
        }

        // #3 레이어링 후보 구성

        // LLM이 고른 레이어링 조합을 최종 코디 판단에 전달할 옷 ID 쌍으로 저장한다.
        public record LayeringPair(Long innerClothesId, Long outerClothesId) {
        }

        /** LLM이 검토할 수 있는 기본 조건만 확인한다. 조합이 어울리는지는 LLM이 판단한다. */
        public boolean isLayeringCandidate(Clothes inner, Clothes outer) {
                Long innerGroup = inner.getSameGroupId() == null ? inner.getClothesId() : inner.getSameGroupId();
                Long outerGroup = outer.getSameGroupId() == null ? outer.getClothesId() : outer.getSameGroupId();
                return !innerGroup.equals(outerGroup)
                                && inner.getCategory() == ClothesCategory.TOP
                                && (inner.isLayerable() || outer.isLayerable())
                                && (outer.getCategory() == ClothesCategory.TOP
                                                || outer.getCategory() == ClothesCategory.ONE_PIECE);
        }

        public boolean hasLayeringCandidates(List<Clothes> clothes) {
                return clothes.stream().anyMatch(inner -> clothes.stream()
                                .anyMatch(outer -> isLayeringCandidate(inner, outer)));
        }

        // 도구에서 거절한 ID와 이유를 LLM이 보고 다음 선택을 고칠 수 있게 돌려준다.
        public List<String> validateLayeringPairs(List<Clothes> clothes, List<LayeringPair> pairs) {
                if (pairs == null) return List.of("pairs는 null 대신 배열로 전달해야 합니다.");
                Map<Long, Clothes> byId = clothes.stream().collect(Collectors.toMap(Clothes::getClothesId,
                                item -> item));
                List<String> errors = new ArrayList<>();
                Set<LayeringPair> seen = new java.util.HashSet<>();
                for (LayeringPair pair : pairs) {
                        if (pair == null || pair.innerClothesId() == null || pair.outerClothesId() == null) {
                                errors.add("각 조합에 innerClothesId와 outerClothesId가 필요합니다.");
                                continue;
                        }
                        String ids = "안쪽 %d번, 바깥쪽 %d번: ".formatted(pair.innerClothesId(), pair.outerClothesId());
                        Clothes inner = byId.get(pair.innerClothesId());
                        Clothes outer = byId.get(pair.outerClothesId());
                        if (inner == null || outer == null) {
                                errors.add(ids + "추천 후보에 없는 옷 ID입니다.");
                                continue;
                        }
                        if (!seen.add(pair)) errors.add(ids + "같은 안팎 조합이 중복되었습니다.");
                        Long innerGroup = inner.getSameGroupId() == null ? inner.getClothesId() : inner.getSameGroupId();
                        Long outerGroup = outer.getSameGroupId() == null ? outer.getClothesId() : outer.getSameGroupId();
                        if (inner.getClothesId().equals(outer.getClothesId()) || innerGroup.equals(outerGroup)) {
                                errors.add(ids + "같은 옷 또는 같은 묶음의 옷끼리는 겹쳐 입을 수 없습니다.");
                        }
                        if (inner.getCategory() != ClothesCategory.TOP) errors.add(ids + "안쪽 옷은 TOP이어야 합니다.");
                        if (outer.getCategory() != ClothesCategory.TOP && outer.getCategory() != ClothesCategory.ONE_PIECE) {
                                errors.add(ids + "바깥쪽 옷은 TOP 또는 ONE_PIECE여야 합니다.");
                        }
                        if (!inner.isLayerable() && !outer.isLayerable()) {
                                errors.add(ids + "두 옷 모두 layerable=false입니다.");
                        }
                }
                return List.copyOf(errors);
        }

        // 추천 데이터와 후보 목록 준비

        /** 규칙 처리와 향후 LLM 전달에 사용할 데이터. 시점별 계절 그룹을 포함한다. */
        public record RecommendationData(
                        TodayRoute route,
                        WeatherSnapshot weather,
                        List<OutdoorMoment> moments,
                        UserSetting userSetting,
                        boolean unwell,
                        WarmthResult warmth,
                        boolean largeTempRange,
                        Preference preference,
                        List<PreferenceTrait> activePreferenceStatements,
                        List<PreferenceTrait> allPreferenceStatements,
                        List<PreferenceHistory> preferenceHistories,
                        Map<ClothesCategory, List<Clothes>> clothesByCategory,
                        Map<Long, List<OccasionTag>> clothesOccasionTags,
                        List<MomentSeason> momentSeasons,
                        List<MomentWeatherFactors> momentWeatherFactors,
                        List<ClothesQuantity> clothesQuantities,
                        TemperatureSelection temperatureSelection,
                        List<LayeringPair> layeringPairs,
                        Map<Long, String> storageLocationNames,
                        List<Feedback> recentFeedbacks,
                        TemperatureChoicePrompt temperatureChoicePrompt,
                        TemperatureChoice temperatureChoice) {

                public RecommendationData withLayeringPairs(List<LayeringPair> pairs) {
                        return new RecommendationData(route, weather, moments, userSetting, unwell, warmth,
                                        largeTempRange, preference, activePreferenceStatements, allPreferenceStatements,
                                        preferenceHistories, clothesByCategory, clothesOccasionTags, momentSeasons,
                                        momentWeatherFactors, clothesQuantities, temperatureSelection, List.copyOf(pairs),
                                        storageLocationNames, recentFeedbacks, temperatureChoicePrompt, temperatureChoice);
                }
        }

        // 양말·액세서리·신발은 추천 기준 계절과 반대되는 계절 용도를 제외한다.
        public static boolean isSeasonAllowed(Clothes clothes, SeasonGroup season) {
                boolean target = clothes.getCategory() == ClothesCategory.SOCKS
                                || clothes.getCategory() == ClothesCategory.ACCESSORY
                                || clothes.getCategory() == ClothesCategory.SHOES;
                SeasonUse seasonUse = clothes.getSeasonUse();
                if (!target || seasonUse == null || seasonUse == SeasonUse.NORMAL) {
                        return true;
                }
                if (season == null) {
                        throw new IllegalArgumentException("계절 용도를 확인할 추천 기준 계절이 없습니다.");
                }
                return switch (season) {
                        case SPRING_SUMMER -> seasonUse != SeasonUse.WINTER;
                        case AUTUMN_WINTER -> seasonUse != SeasonUse.SUMMER;
                };
        }

        // RecommendationService가 수집한 동선·날씨·사용자 설정·보온 계산 결과·성향·옷장 정보를 전달받는다.
        // 전달받은 데이터에 규칙을 적용하고 RecommendationData로 묶어 반환한다.
        public RecommendationData prepare(TodayRoute route, WeatherSnapshot weather,
                        List<OutdoorMoment> moments, UserSetting userSetting, boolean unwell,
                        WarmthResult warmth, Preference preference,
                        List<PreferenceTrait> activePreferenceStatements,
                        List<PreferenceTrait> allPreferenceStatements,
                        List<PreferenceHistory> preferenceHistories, List<Clothes> clothes,
                        Map<Long, List<OccasionTag>> clothesOccasionTags,
                        WearRecordResponse yesterdayRecord,
                        Map<Long, String> storageLocationNames, List<Feedback> recentFeedbacks,
                        TemperatureSelection temperatureSelection, TemperatureChoicePrompt temperatureChoicePrompt,
                        TemperatureChoice temperatureChoice) {
                // Service에서 받은 판단으로 기준 시점을 확정한 뒤 계절·후보 필터링을 이어간다.
                temperatureSelection = resolveTemperatureSelection(temperatureSelection, temperatureChoice, warmth);

                List<MomentSeason> momentSeasons = buildMomentSeasons(temperatureSelection);
                List<MomentWeatherFactors> momentWeatherFactors = buildMomentWeatherFactors(momentSeasons);
                SeasonGroup selectedSeason = momentSeasons.isEmpty() ? null : momentSeasons.getFirst().seasonGroup();

                // 몸 상태는 RecommendationService가 보온 계산에 사용한 인자 unwell을 그대로 사용한다.
                // userSetting에는 별도로 저장된 몸 상태와 보온 방식·추위·더위 민감도 등이 담긴다.

                // 추천 전용 보유 수량은 여기서 기존 DAO로 조회한다.
                // 사용자 ID는 RecommendationService가 전달한 성향 정보에서 가져온다.
                List<ClothesQuantity> clothesQuantities = clothesDao.countByClothesId(preference.getUserId());
                Map<Long, Long> quantitiesByGroup = clothesQuantities.stream()
                                .collect(Collectors.toMap(ClothesQuantity::representativeId,
                                                ClothesQuantity::quantity));

                // 어제 코디 1건에 포함된 옷 ID를 모은다. 기록이 없으면 착용 이력을 이유로 제외하지 않는다.
                Set<Long> yesterdayClothesIds = yesterdayRecord == null
                                ? Set.of()
                                : yesterdayRecord.getClothes().stream()
                                                .map(WearRecordClothesItem::getClothesId)
                                                .collect(Collectors.toSet());

                // 바로 입을 수 있는 옷 중, 한 벌만 보유하고 어제 입은 옷을 제외한다.
                List<Clothes> eligibleClothes = clothes.stream()
                                .filter(item -> item.getDeletedAt() == null)
                                .filter(item -> item.getStorageStatus() == StorageStatus.AVAILABLE)
                                .filter(item -> isSeasonAllowed(item, selectedSeason))
                                .filter(item -> {
                                        Long groupId = item.getSameGroupId() == null
                                                        ? item.getClothesId()
                                                        : item.getSameGroupId();
                                        // 모든 후보의 보유 수량은 반드시 조회되며 최소 1벌이다.
                                        long quantity = quantitiesByGroup.get(groupId);
                                        boolean wornYesterday = yesterdayClothesIds.contains(item.getClothesId());
                                        return !(quantity == 1 && wornYesterday);
                                })
                                .toList();

                // 제외 결과를 반영한 옷만 카테고리별로 묶는다.
                Map<ClothesCategory, List<Clothes>> clothesByCategory = eligibleClothes.stream()
                                .collect(Collectors.groupingBy(Clothes::getCategory));

                // RecommendationService에서 전달받은 보온 계산 결과의 큰 일교차 여부
                boolean largeTempRange = warmth.isLargeTempRange();

                // 착용 상황은 옷 ID별 clothesOccasionTags로 전달한다.
                // Clothes의 보관 위치 ID를 storageLocationNames와 연결하면 위치 이름을 확인할 수 있다.

                return new RecommendationData(route, weather, moments, userSetting, unwell,
                                warmth, largeTempRange, preference, activePreferenceStatements,
                                allPreferenceStatements, preferenceHistories, clothesByCategory, clothesOccasionTags,
                                momentSeasons, momentWeatherFactors, clothesQuantities, temperatureSelection,
                                List.of(), storageLocationNames, recentFeedbacks, temperatureChoicePrompt,
                                temperatureChoice);
        }

        // 최종 조합과 허용 후보 검증

        // duplicateCategories는 허용 여부와 관계없이 조합 안에서 중복된 카테고리다.
        public record OutfitCombinationCheck(List<ClothesCategory> duplicateCategories,
                        boolean hasRepeatedClothes, boolean canCombine) {
        }

        /** 조합 안에서 두 번 이상 등장하는 옷 카테고리를 찾는다. */
        public List<ClothesCategory> findDuplicateCategories(List<Clothes> outfit) {
                return outfit.stream()
                                .collect(Collectors.groupingBy(Clothes::getCategory, Collectors.counting()))
                                .entrySet().stream()
                                .filter(entry -> entry.getValue() > 1)
                                .map(Map.Entry::getKey)
                                .toList();
        }

        /** 선택한 옷 조합의 카테고리 중복과 겹쳐 입기 가능 여부를 검사한다. */
        public OutfitCombinationCheck checkCombination(List<Clothes> outfit) {
                Map<ClothesCategory, List<Clothes>> byCategory = outfit.stream()
                                .collect(Collectors.groupingBy(Clothes::getCategory));

                // 같은 옷을 여러 번 넣거나 같은 묶음의 여분을 중복해서 넣는 조합은 허용하지 않는다.
                boolean hasRepeatedClothes = outfit.stream()
                                .map(item -> item.getSameGroupId() == null ? item.getClothesId()
                                                : item.getSameGroupId())
                                .distinct().count() != outfit.size();

                boolean categoriesCompatible = byCategory.entrySet().stream()
                                .allMatch(entry -> switch (entry.getKey()) {
                                        // false + false 조합을 막고, true + false와 true + true는 허용한다.
                                        case TOP -> entry.getValue().stream().filter(item -> !item.isLayerable())
                                                        .count() <= 1;
                                        // 레이어링 예외 외에는 액세서리·소지품을 포함해 카테고리 중복을 금지한다.
                                        default -> entry.getValue().size() <= 1;
                                });

                // 상의와 원피스도 false + false 조합만 제외한다. 어울리는지는 LLM의 조합 결과를 사용한다.
                boolean dressLayeringAllowed = !byCategory.containsKey(ClothesCategory.TOP)
                                || byCategory.getOrDefault(ClothesCategory.ONE_PIECE, List.of()).stream()
                                                .allMatch(dress -> byCategory.get(ClothesCategory.TOP).stream()
                                                                .allMatch(top -> top.isLayerable()
                                                                                || dress.isLayerable()));

                return new OutfitCombinationCheck(findDuplicateCategories(outfit), hasRepeatedClothes,
                                !hasRepeatedClothes && categoriesCompatible && dressLayeringAllowed);
        }

        public record ValidatedOutfit(List<Clothes> wear, List<Clothes> bring,
                        List<LayeringPair> layeringPairs) {
        }

        // 최종 LLM이 옷을 고르면, 실제 후보와 기본 코디·레이어링 조건을 모두 확인한다.
        public ValidatedOutfit validateOutfit(RecommendationData data, List<Long> wearIds,
                        List<Long> bringIds, List<LayeringPair> layeringPairs) {
                if (bringIds == null || layeringPairs == null) {
                        throw new IllegalArgumentException("챙길 옷과 레이어링 목록은 빈 배열이라도 필요합니다.");
                }
                List<Clothes> wear = validateRecommendedClothes(data, wearIds);
                List<Clothes> bring = bringIds.isEmpty() ? List.of() : validateRecommendedClothes(data, bringIds);
                List<Clothes> all = Stream.concat(wear.stream(), bring.stream()).toList();
                if (checkCombination(all).hasRepeatedClothes()
                                || !checkCombination(wear).canCombine() || !checkCombination(bring).canCombine()) {
                        throw new IllegalArgumentException("같은 옷의 중복 또는 함께 입을 수 없는 조합입니다.");
                }
                if (wear.stream().anyMatch(item -> item.getCategory() == ClothesCategory.CARRY_ITEM
                                || item.getClo() == null || item.getClo().signum() < 0)) {
                        throw new IllegalArgumentException("입는 옷에는 보온력이 있는 의류만 선택하세요. 소지품은 BRING입니다.");
                }
                long tops = wear.stream().filter(item -> item.getCategory() == ClothesCategory.TOP).count();
                long bottoms = wear.stream().filter(item -> item.getCategory() == ClothesCategory.BOTTOM).count();
                long dresses = wear.stream().filter(item -> item.getCategory() == ClothesCategory.ONE_PIECE).count();
                if (!((dresses == 1 && bottoms == 0) || (dresses == 0 && tops >= 1 && bottoms == 1))) {
                        throw new IllegalArgumentException("상의와 하의, 또는 원피스로 기본 코디를 완성해야 합니다.");
                }
                List<Long> layeredIds = wear.stream()
                                .filter(item -> item.getCategory() == ClothesCategory.TOP
                                                || item.getCategory() == ClothesCategory.ONE_PIECE)
                                .map(Clothes::getClothesId).toList();
                if (layeredIds.size() > 2 || (layeredIds.size() == 1 && !layeringPairs.isEmpty())
                                || (layeredIds.size() == 2 && (layeringPairs.size() != 1
                                                || !data.layeringPairs().contains(layeringPairs.getFirst())
                                                || !layeredIds.contains(layeringPairs.getFirst().innerClothesId())
                                                || !layeredIds.contains(layeringPairs.getFirst().outerClothesId())))) {
                        throw new IllegalArgumentException("겹쳐 입는 두 옷은 검토된 레이어링 후보 한 쌍이어야 합니다.");
                }
                return new ValidatedOutfit(wear, bring, List.copyOf(layeringPairs));
        }

        // 최종 LLM이 적합한 조합을 고르지 못하면 일반 코디 중 실제 보온력이 가까운 것을 고른다.
        // 비교 계산과 이전 추천 제외는 RecommendationService가 이어서 한다.
        public Stream<ValidatedOutfit> ordinaryOutfits(RecommendationData data) {
                Stream<List<Clothes>> separates = wearable(data, ClothesCategory.TOP).stream()
                                .flatMap(top -> wearable(data, ClothesCategory.BOTTOM).stream()
                                                .map(bottom -> List.of(top, bottom)));
                Stream<List<Clothes>> dresses = wearable(data, ClothesCategory.ONE_PIECE).stream().map(List::of);
                List<Clothes> outers = wearable(data, ClothesCategory.OUTER);
                List<Clothes> footwear = Stream.of(ClothesCategory.SHOES, ClothesCategory.SOCKS)
                                .flatMap(category -> wearable(data, category).stream().limit(1)).toList();
                return Stream.concat(separates, dresses)
                                .flatMap(body -> Stream
                                                .concat(Stream.of(List.<Clothes>of()), outers.stream().map(List::of))
                                                .map(outer -> {
                                                        List<Clothes> wear = new ArrayList<>(body);
                                                        wear.addAll(outer);
                                                        wear.addAll(footwear);
                                                        return wear;
                                                }))
                                .filter(wear -> checkCombination(wear).canCombine())
                                .map(wear -> new ValidatedOutfit(List.copyOf(wear), List.of(), List.of()));
        }

        private List<Clothes> wearable(RecommendationData data, ClothesCategory category) {
                return data.clothesByCategory().getOrDefault(category, List.of()).stream()
                                .filter(item -> item.getClo() != null && item.getClo().signum() >= 0)
                                .sorted(Comparator.comparing(Clothes::getClothesId)).toList();
        }

        /**
         * LLM이 반환한 옷 ID가 전달한 최종 허용 후보에 포함되는지 검사한다.
         * data에는 실제 LLM에 전달한 후보 목록을 사용한다.
         * 통과하면 반환 ID 순서대로 서버의 Clothes 객체를 돌려준다. 조합 검사는 별도로 수행한다.
         */
        public List<Clothes> validateRecommendedClothes(RecommendationData data, List<Long> recommendedClothesIds) {
                if (recommendedClothesIds == null || recommendedClothesIds.isEmpty()) {
                        throw new IllegalArgumentException("추천된 옷 ID 목록이 비어 있습니다.");
                }

                Map<Long, Clothes> allowedClothesById = data.clothesByCategory().values().stream()
                                .flatMap(List::stream)
                                .collect(Collectors.toMap(Clothes::getClothesId, item -> item));
                SeasonGroup selectedSeason = data.momentSeasons().isEmpty()
                                ? null : data.momentSeasons().getFirst().seasonGroup();

                return recommendedClothesIds.stream()
                                .map(clothesId -> {
                                        if (clothesId == null) {
                                                throw new IllegalArgumentException("추천된 옷 ID는 null일 수 없습니다.");
                                        }
                                        Clothes clothes = allowedClothesById.get(clothesId);
                                        if (clothes == null) {
                                                throw new IllegalArgumentException("허용된 후보에 없는 옷 ID입니다: " + clothesId);
                                        }
                                        if (!isSeasonAllowed(clothes, selectedSeason)) {
                                                throw new IllegalArgumentException("추천 계절에 맞지 않는 계절 용도의 옷입니다.");
                                        }
                                        return clothes;
                                })
                                .toList();
        }

        // 여기까지 모은 추천 데이터를 JSON 문자열로 만들어 다음 LLM에 전달할 수 있게 한다.
        public String toRecommendationJson(RecommendationData data) {
                try {
                        return objectMapper.writeValueAsString(data);
                } catch (JsonProcessingException exception) {
                        throw new IllegalStateException("추천 데이터를 JSON으로 변환하지 못했습니다.", exception);
                }
        }
}
