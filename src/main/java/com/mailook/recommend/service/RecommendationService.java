package com.mailook.recommend.service;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.mailook.ai.recommend.LlmRecommender;
import com.mailook.ai.recommend.LlmRecommender.OutfitExplanation;
import com.mailook.ai.recommend.LlmRecommender.OutfitSelection;
import com.mailook.ai.recommend.RecommendDecisionChat;
import com.mailook.ai.recommend.RecommendDecisionChat.PlaceStay;
import com.mailook.ai.recommend.RecommendDecisionChat.TemperatureChoicePrompt;
import com.mailook.closet.entity.Clothes;
import com.mailook.closet.entity.StorageLocation;
import com.mailook.closet.enums.ClothesCategory;
import com.mailook.closet.enums.OccasionTag;
import com.mailook.closet.enums.StorageStatus;
import com.mailook.closet.service.ClothesService;
import com.mailook.closet.service.StorageLocationService;
import com.mailook.feedback.entity.Feedback;
import com.mailook.feedback.service.FeedbackService;
import com.mailook.global.enums.Situation;
import com.mailook.global.exception.BusinessException;
import com.mailook.global.exception.ErrorCode;
import com.mailook.place.entity.Pupdate;
import com.mailook.place.entity.TodayRoute;
import com.mailook.place.enums.PlaceEnvironment;
import com.mailook.place.enums.PlaceType;
import com.mailook.place.service.RouteService;
import com.mailook.preference.entity.Preference;
import com.mailook.preference.service.PreferenceService;
import com.mailook.recommend.dao.RecommendationDao;
import com.mailook.recommend.entity.Recommendation;
import com.mailook.recommend.entity.RecommendationItem;
import com.mailook.recommend.entity.RecommendationWeather;
import com.mailook.recommend.enums.ItemRole;
import com.mailook.recommend.service.RuleRecommender.RecommendationData;
import com.mailook.recommend.service.RuleRecommender.ValidatedOutfit;
import com.mailook.user.entity.UserSetting;
import com.mailook.user.service.UserSettingService;
import com.mailook.warmth.dto.WarmthResult;
import com.mailook.warmth.service.WarmthCalculator;
import com.mailook.wear.dto.WearRecordResponse;
import com.mailook.wear.service.WearRecordService;
import com.mailook.weather.dto.OutdoorMoment;
import com.mailook.weather.entity.WeatherSnapshot;
import com.mailook.weather.enums.WeatherKind;
import com.mailook.weather.service.OutdoorMomentService;
import com.mailook.weather.service.WeatherService;

@Service
public class RecommendationService {

    private static final Logger log = LoggerFactory.getLogger(RecommendationService.class);
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final int MAX_OUTFIT_ATTEMPTS = 3;

    private final RouteService routeService;
    private final OutdoorMomentService outdoorMomentService;
    private final WeatherService weatherService;
    private final UserSettingService userSettingService;
    private final WarmthCalculator warmthCalculator;
    private final ClothesService clothesService;
    private final PreferenceService preferenceService;
    private final RuleRecommender ruleRecommender;
    private final WearRecordService wearRecordService;
    private final StorageLocationService storageLocationService;
    private final FeedbackService feedbackService;
    private final RecommendationDao recommendationDao;
    private final LlmRecommender llmRecommender;
    private final RecommendDecisionChat recommendDecisionChat;
    private final BringItemService bringItemService;
    private final TransactionTemplate writeTransaction;

    public RecommendationService(RouteService routeService, OutdoorMomentService outdoorMomentService,
            WeatherService weatherService,
            UserSettingService userSettingService, WarmthCalculator warmthCalculator,
            ClothesService clothesService, PreferenceService preferenceService, RuleRecommender ruleRecommender,
            WearRecordService wearRecordService, StorageLocationService storageLocationService,
            FeedbackService feedbackService, RecommendationDao recommendationDao, LlmRecommender llmRecommender,
            PlatformTransactionManager transactionManager, BringItemService bringItemService,
            RecommendDecisionChat recommendDecisionChat) {
        this.routeService = routeService;
        this.outdoorMomentService = outdoorMomentService;
        this.weatherService = weatherService;
        this.userSettingService = userSettingService;
        this.warmthCalculator = warmthCalculator;
        this.clothesService = clothesService;
        this.preferenceService = preferenceService;
        this.ruleRecommender = ruleRecommender;
        this.wearRecordService = wearRecordService;
        this.storageLocationService = storageLocationService;
        this.feedbackService = feedbackService;
        this.recommendationDao = recommendationDao;
        this.llmRecommender = llmRecommender;
        this.recommendDecisionChat = recommendDecisionChat;
        this.bringItemService = bringItemService;
        this.writeTransaction = new TransactionTemplate(transactionManager);
    }

    // 컨트롤러를 연결할 때 사용할 입력이다. 생략한 값은 저장된 설정과 오늘 동선으로 채운다.
    // todayPlaceIds로 오늘 동선의 활동 장소들을 선택한다. 생략하거나 비우면 원래 동선을 모두 사용한다.
    public record RecommendationOptions(Situation situation, Boolean unwell, List<Long> todayPlaceIds) {
    }

    public record RecommendedItem(Long clothesId, String name, ClothesCategory category, String imageUrl,
            ItemRole role, String reason, Long storageLocationId, String storageLocationName) {
    }

    // 날씨는 저장 당시 스냅샷 ID를 유지한다. 조회 요청에서 새 예보를 가져와 덮어쓰지 않는다.
    public record RecommendationView(Long recommendationId, LocalDate recommendDate, Situation situation,
            boolean unwell, String reason, LocalDateTime createdAt,
            List<RecommendedItem> items, List<RecommendationWeather> weathers) {
    }

    // 오늘 화면을 열 때는 저장된 최신 추천만 읽는다. 없으면 null이며 LLM을 호출하지 않는다.
    public RecommendationView getTodayRecommendation(Long userId) {
        Recommendation saved = recommendationDao.findLatestByUserIdAndRecommendDate(userId, LocalDate.now(SEOUL));
        return saved == null ? null : readView(userId, saved);
    }

    // 새 추천과 새벽 배치는 같은 생성 흐름을 사용한다. 기존 추천을 수정하지 않는다.
    public RecommendationView createRecommendation(Long userId, RecommendationOptions options) {
        return generate(userId, options, List.of());
    }

    // 본인의 이전 추천을 확인한 뒤, 입는 옷의 구성이 달라진 새 버전을 만든다.
    public RecommendationView regenerateRecommendation(Long userId, Long recommendationId) {
        Recommendation previous = recommendationDao.findByIdAndUserId(recommendationId, userId);
        if (previous == null) throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, null);
        if (!LocalDate.now(SEOUL).equals(previous.getRecommendDate())) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "오늘 추천만 다른 조합으로 바꿀 수 있습니다.", null);
        }
        List<Long> previousWearIds = recommendationDao
                .findItemsByRecommendationIdAndUserId(recommendationId, userId).stream()
                .filter(item -> item.getRole() == ItemRole.WEAR).map(RecommendationItem::getClothesId).toList();
        return generate(userId, new RecommendationOptions(previous.getSituation(), previous.isUnwell(), null),
                previousWearIds);
    }

    private RecommendationView generate(Long userId, RecommendationOptions options, List<Long> previousWearIds) {
        RecommendationContext context = collectContext(userId, options);
        CalculatedOutfit selected = selectOutfit(context, previousWearIds);
        List<BringItemService.SelectedClothes> selectedTopsAndOuters = selected.outfit().wear().stream()
                .filter(item -> item.getCategory() == ClothesCategory.TOP
                        || item.getCategory() == ClothesCategory.OUTER)
                .map(item -> new BringItemService.SelectedClothes(item.getClothesId(), item.getSameGroupId(),
                        item.getCategory(), item.getClo()))
                .toList();
        BringItemService.BringItemData bringItemData = bringItemService.prepare(
                context.data().route(), context.data().moments(), context.snapshots(),
                context.data().momentSeasons(), context.situation(), selectedTopsAndOuters);
        OutfitExplanation explanation = llmRecommender.explain(context.data(), context.situation(),
                context.snapshots(), selected.outfit(), selected.warmth());
        BringItemService.SuggestedItems suggestions = bringItemService.recommendSuggestedItems(userId, bringItemData);

        // 날씨와 LLM 처리가 끝난 뒤, 추천·옷·날씨 연결 정보만 한 번에 저장한다.
        Recommendation saved = writeTransaction.execute(status -> save(userId, context, selected, explanation));
        // 옷 추천은 먼저 확정한다. 아이템 추가 저장 실패도 기존 코디 저장을 취소하지 않는다.
        try {
            bringItemService.saveSuggestedItems(userId, saved.getRecommendationId(), suggestions);
        } catch (RuntimeException exception) {
            log.warn("아이템 추가 저장 실패로 기존 옷 추천만 반환합니다. recommendationId={}",
                    saved.getRecommendationId(), exception);
        }
        RecommendationView view = readView(userId, saved);
        log.info("[아이템 추천] 최종 API 응답 recommendationId={}, bringItems={}", saved.getRecommendationId(),
                view.items().stream().filter(item -> item.role() == ItemRole.BRING).toList());
        return view;
    }

    // 기존 디버그 컨트롤러의 호출 형태를 유지한다. 좌표·보정값·옷 보온력은 서버 데이터로 정한다.
    public RecommendationData collectRecommendationData(Long userId, int nx, int ny, LocalDateTime forecastAt,
            List<Double> outfitClos, List<Double> innerClos, List<Double> indoorTemps,
            double coldOffset, double heatOffset, boolean unwell) {
        return collectContext(userId, new RecommendationOptions(null, unwell, null)).data();
    }

    private record RecommendationContext(RecommendationData data, Situation situation,
            Map<Integer, WeatherSnapshot> snapshots, List<Double> indoorTemps) {
    }

    private RecommendationContext collectContext(Long userId, RecommendationOptions options) {
        if (options == null) options = new RecommendationOptions(null, null, null);
        // 빈 목록은 기존처럼 요일 기본 동선을 사용하고, 선택한 장소는 요일과 관계없이 조회한다.
        List<Long> todayPlaceIds = options.todayPlaceIds();
        if (todayPlaceIds != null && todayPlaceIds.isEmpty()) todayPlaceIds = null;
        TodayRoute route = selectRoute(routeService.getTodayRoute(userId, todayPlaceIds), todayPlaceIds);
        Pupdate departure = route.places().getFirst();
        List<Pupdate> destinations = route.places().stream()
                .filter(place -> place.getPlaceType() == PlaceType.ACTIVITY).toList();
        if (departure.getDepartTime() == null || destinations.stream().anyMatch(place -> place.getArriveTime() == null)) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "출발 시각과 각 목적지의 도착 시각이 필요합니다.", null);
        }
        UserSetting settings = userSettingService.getSetting(userId);
        Preference preference = preferenceService.getPreference(userId);
        boolean unwell = options.unwell() != null ? options.unwell() : settings != null && settings.isUnwell();
        Situation situation = options.situation() != null ? options.situation() : inferSituation(destinations);
        List<Double> indoorTemps = indoorTemps(destinations);

        // OutdoorMomentService가 정리한 이동·야외 체류·귀가 시점을 보온 계산과 LLM 판단에 함께 사용한다.
        List<OutdoorMoment> moments = outdoorMomentService.build(userId, route.date(), route.places());
        if (moments.isEmpty()) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "추천에 사용할 날씨 시점이 없습니다.", null);
        }
        LocalDateTime now = LocalDateTime.now(SEOUL);
        Map<Integer, WeatherSnapshot> snapshots = new LinkedHashMap<>();
        // 정리된 각 시점에 상세 날씨와 저장용 스냅샷 ID를 연결한다.
        for (OutdoorMoment moment : moments) {
            WeatherSnapshot snapshot = weatherService.getSnapshot(moment.getNx(), moment.getNy(),
                    moment.getForecastAt(), WeatherKind.FORECAST, now);
            moment.setFeelsLike(snapshot.getFeelsLike());
            snapshots.put(moment.getSeq(), snapshot);
        }
        WeatherSnapshot firstSnapshot = snapshots.get(moments.getFirst().getSeq());
        RuleRecommender.TemperatureSelection selection = ruleRecommender.selectTemperature(moments);
        List<Feedback> feedbacks = selection.requiresLlmChoice()
                ? feedbackService.getRecommendationFeedback(userId) : List.of();

        // 아직 옷을 고르기 전이므로 필요한 보온력만 준비한다. 실제 조합 보온력은 선택 후 다시 계산한다.
        WarmthResult target = warmthCalculator.calcOutfitWarmth(List.of(), List.of(), moments, indoorTemps,
                preference.getColdOffset(), preference.getHeatOffset(), unwell);
        var activeTraits = preferenceService.getActiveTraits(userId);
        TemperatureChoicePrompt temperaturePrompt = selection.requiresLlmChoice()
                ? new TemperatureChoicePrompt(moments, destinations.stream().map(this::placeStay).toList(),
                        target.isLargeTempRange(), feedbacks, settings, preference, activeTraits)
                : null;
        // 기준 시점 판단 → 계절·옷 후보 필터링 → 레이어링 판단 순서로 진행한다.
        var temperatureChoice = temperaturePrompt == null ? null : recommendDecisionChat.chooseTemperature(temperaturePrompt);
        List<Clothes> clothes = clothesService.findAll(userId, null, StorageStatus.AVAILABLE, Integer.MAX_VALUE, 0);
        Map<Long, List<OccasionTag>> tags = new HashMap<>();
        for (Clothes item : clothes) tags.put(item.getClothesId(), clothesService.findTags(item));
        WearRecordResponse yesterday = wearRecordService.findByDate(userId, route.date().minusDays(1));
        RecommendationData data = ruleRecommender.prepare(route, firstSnapshot, moments, settings, unwell,
                target, preference, activeTraits, preferenceService.getTraits(userId, true),
                preferenceService.getHistories(userId, 20, 0), clothes, tags, yesterday,
                storageLocationNames(userId), feedbacks, selection, temperaturePrompt, temperatureChoice);
        List<Clothes> layeringClothes = data.clothesByCategory().values().stream().flatMap(List::stream).toList();
        if (ruleRecommender.hasLayeringCandidates(layeringClothes)) {
            var layeringPairs = recommendDecisionChat.recommendLayeringPairs(layeringClothes, tags,
                    pairs -> ruleRecommender.validateLayeringPairs(layeringClothes, pairs));
            data = data.withLayeringPairs(layeringPairs);
        }
        return new RecommendationContext(data, situation, snapshots, indoorTemps);
    }

    private PlaceStay placeStay(Pupdate place) {
        Long minutes = null;
        if (place.getArriveTime() != null && place.getLeaveTime() != null) {
            long difference = Duration.between(place.getArriveTime(), place.getLeaveTime()).toMinutes();
            minutes = difference < 0 ? difference + 24 * 60 : difference;
        }
        return new PlaceStay(place.getPlaceId(), place.getName(), place.getArriveTime(), place.getLeaveTime(),
                place.getEnvironment(), minutes);
    }

    private TodayRoute selectRoute(TodayRoute route, List<Long> todayPlaceIds) {
        Pupdate departure = route.places().stream().filter(place -> place.getPlaceType() == PlaceType.HOME)
                .findFirst().orElseThrow(() -> new BusinessException(
                        ErrorCode.INVALID_INPUT_VALUE, "출발지 정보가 필요합니다.", null));
        List<Pupdate> destinations = route.places().stream()
                .filter(place -> place.getPlaceType() == PlaceType.ACTIVITY).toList();
        if (todayPlaceIds != null && !todayPlaceIds.isEmpty()) {
            if (todayPlaceIds.stream().anyMatch(id -> id == null || id <= 0)) {
                throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "선택한 활동 장소 ID가 올바르지 않습니다.", null);
            }
            Set<Long> selectedIds = Set.copyOf(todayPlaceIds);
            destinations = destinations.stream().filter(place -> selectedIds.contains(place.getPlaceId())).toList();
        }
        if (destinations.isEmpty()) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "오늘 동선에 활동 장소가 필요합니다.", null);
        }
        List<Pupdate> places = new ArrayList<>();
        places.add(departure);
        places.addAll(destinations);
        Set<Long> placeIds = places.stream().map(Pupdate::getPlaceId).collect(Collectors.toSet());
        return new TodayRoute(route.date(), route.dayOfWeek(), places,
                route.timeline().stream().filter(event -> placeIds.contains(event.placeId())).toList(), route.warnings());
    }

    private Situation inferSituation(List<Pupdate> destinations) {
        Set<PlaceEnvironment> environments = destinations.stream().map(Pupdate::getEnvironment)
                .filter(environment -> environment != null).collect(Collectors.toSet());
        if (environments.contains(PlaceEnvironment.MIXED) || environments.size() > 1) {
            return Situation.MOVING;
        }
        return environments.contains(PlaceEnvironment.OUTDOOR) ? Situation.OUTDOOR : Situation.INDOOR;
    }

    private List<Double> indoorTemps(List<Pupdate> destinations) {
        return destinations.stream()
                .filter(place -> place.getEnvironment() != PlaceEnvironment.OUTDOOR && place.getIndoorTemp() != null)
                .map(place -> switch (place.getIndoorTemp()) {
                    case HOT -> 26.0;
                    case NORMAL -> 22.0;
                    case COLD -> 18.0;
                }).distinct().toList();
    }

    private record CalculatedOutfit(ValidatedOutfit outfit, WarmthResult warmth) {
    }

    private CalculatedOutfit selectOutfit(RecommendationContext context, List<Long> previousWearIds) {
        if (ruleRecommender.ordinaryOutfits(context.data()).findAny().isEmpty()) {
            throw new BusinessException(ErrorCode.CONFLICT, "추천할 상의·하의 또는 원피스가 부족합니다.", null);
        }
        Set<Long> previous = previousWearIds.stream().map(id -> {
            try {
                return groupId(clothesService.findOwned(context.data().preference().getUserId(), id));
            } catch (BusinessException exception) {
                if (exception.getErrorCode() != ErrorCode.CLOTHES_NOT_FOUND) throw exception;
                return id;
            }
        }).collect(Collectors.toSet());
        Comparator<CalculatedOutfit> suitability = Comparator.comparingDouble(this::warmthDifference)
                .thenComparing(candidate -> !candidate.warmth().isIndoorOk());
        CalculatedOutfit fallback = ruleRecommender.ordinaryOutfits(context.data())
                .filter(outfit -> differsFrom(outfit, previous))
                .map(outfit -> calculate(context, outfit)).min(suitability).orElse(null);
        String correction = "";
        for (int attempt = 0; attempt < MAX_OUTFIT_ATTEMPTS; attempt++) {
            try {
                OutfitSelection proposed = llmRecommender.recommendOutfit(context.data(), context.situation(),
                        context.snapshots(), previousWearIds, correction);
                ValidatedOutfit outfit = ruleRecommender.validateOutfit(context.data(), proposed.wearClothesIds(),
                        proposed.bringClothesIds(), proposed.layeringPairs());
                if (!differsFrom(outfit, previous)) {
                    throw new IllegalArgumentException("이전 추천과 입는 옷이 같습니다. 다른 구성을 선택하세요.");
                }
                CalculatedOutfit calculated = calculate(context, outfit);
                // 임의의 보온 허용치를 만들지 않고, 일반 코디와 같은 계산 결과로 비교한다.
                if (fallback == null || suitability.compare(calculated, fallback) <= 0) return calculated;
                correction = "서버 계산: 선택한 조합 clo=%s, 기준 시점과의 보온력 차이=%s, 실내 적합=%s. "
                        .formatted(calculated.warmth().getOutfitClo(), warmthDifference(calculated),
                                calculated.warmth().isIndoorOk())
                        + "일반 코디보다 기준 시점 보온력이 더 잘 맞는 조합을 다시 선택하고 실내 적합성도 참고하세요.";
            } catch (IllegalArgumentException exception) {
                correction = exception.getMessage();
            } catch (BusinessException exception) {
                log.warn("최종 옷 선택 실패로 일반 코디를 사용합니다. code={}", exception.getErrorCode());
                break;
            }
        }
        if (fallback != null) return fallback;
        throw new BusinessException(ErrorCode.CONFLICT,
                previous.isEmpty() ? "추천할 상의·하의 또는 원피스가 부족합니다." : "다른 코디를 만들 수 있는 옷이 부족합니다.", null);
    }

    private boolean differsFrom(ValidatedOutfit outfit, Set<Long> previousWearIds) {
        return previousWearIds.isEmpty() || !outfit.wear().stream().map(this::groupId)
                .collect(Collectors.toSet()).equals(previousWearIds);
    }

    private Long groupId(Clothes item) {
        return item.getSameGroupId() == null ? item.getClothesId() : item.getSameGroupId();
    }

    private CalculatedOutfit calculate(RecommendationContext context, ValidatedOutfit outfit) {
        List<Double> wearClos = outfit.wear().stream().map(item -> item.getClo().doubleValue()).toList();
        List<Double> innerClos = outfit.wear().stream()
                .filter(item -> item.getCategory() != ClothesCategory.OUTER
                        && item.getCategory() != ClothesCategory.ACCESSORY)
                .map(item -> item.getClo().doubleValue()).toList();
        RecommendationData data = context.data();
        WarmthResult warmth = warmthCalculator.calcOutfitWarmth(wearClos, innerClos, data.moments(),
                context.indoorTemps(), data.preference().getColdOffset(), data.preference().getHeatOffset(), data.unwell());
        int decidingSeq = data.temperatureSelection().candidates().getFirst().getSeq();
        warmth.getMoments().forEach(moment -> moment.setDeciding(moment.getSeq() == decidingSeq));
        return new CalculatedOutfit(outfit, warmth);
    }

    private double warmthDifference(CalculatedOutfit calculated) {
        return calculated.warmth().getMoments().stream().filter(moment -> moment.isDeciding())
                .mapToDouble(moment -> Math.abs(moment.getDiff())).findFirst().orElseThrow();
    }

    private Recommendation save(Long userId, RecommendationContext context, CalculatedOutfit selected,
            OutfitExplanation explanation) {
        // 생성 중 옷이 삭제되거나 보관 상태·보온력이 바뀌었다면 오래된 결과를 저장하지 않는다.
        Stream.concat(selected.outfit().wear().stream(), selected.outfit().bring().stream()).forEach(item -> {
            Clothes current = clothesService.findOwned(userId, item.getClothesId());
            if (current.getStorageStatus() != StorageStatus.AVAILABLE
                    || !java.util.Objects.equals(current.getClo(), item.getClo())) {
                throw new BusinessException(ErrorCode.CONFLICT, "옷장 정보가 바뀌어 다시 추천을 받아야 합니다.", null);
            }
        });
        Recommendation recommendation = new Recommendation();
        recommendation.setUserId(userId);
        recommendation.setRecommendDate(context.data().route().date());
        recommendation.setSituation(context.situation());
        recommendation.setUnwell(context.data().unwell());
        recommendation.setReason(explanation.reason());
        requireInserted(recommendationDao.insertRecommendation(recommendation));
        if (recommendation.getRecommendationId() == null) throw new IllegalStateException("추천 저장 ID가 없습니다.");
        for (Clothes item : selected.outfit().wear()) {
            saveItem(recommendation.getRecommendationId(), item.getClothesId(), ItemRole.WEAR, null);
        }
        for (Clothes item : selected.outfit().bring()) {
            saveItem(recommendation.getRecommendationId(), item.getClothesId(), ItemRole.BRING, null);
        }
        for (OutdoorMoment moment : context.data().moments()) {
            var calculated = selected.warmth().getMoments().stream()
                    .filter(value -> value.getSeq() == moment.getSeq()).findFirst().orElseThrow();
            RecommendationWeather weather = new RecommendationWeather();
            weather.setRecommendationId(recommendation.getRecommendationId());
            weather.setSeq(moment.getSeq());
            weather.setMoment(moment.getMoment());
            weather.setPlaceId(moment.getPlaceId());
            weather.setWeatherSnapshotId(context.snapshots().get(moment.getSeq()).getWeatherSnapshotId());
            weather.setRequiredClo(calculated.getRequiredClo());
            weather.setDeciding(calculated.isDeciding());
            requireInserted(recommendationDao.insertRecommendationWeather(weather));
        }
        Recommendation saved = recommendationDao.findByIdAndUserId(recommendation.getRecommendationId(), userId);
        if (saved == null) throw new IllegalStateException("저장한 추천을 찾을 수 없습니다.");
        return saved;
    }

    private void saveItem(Long recommendationId, Long clothesId, ItemRole role, String reason) {
        RecommendationItem item = new RecommendationItem();
        item.setRecommendationId(recommendationId);
        item.setClothesId(clothesId);
        item.setRole(role);
        item.setReason(reason);
        requireInserted(recommendationDao.insertRecommendationItem(item));
    }

    private void requireInserted(int count) {
        if (count != 1) throw new IllegalStateException("추천 정보를 저장하지 못했습니다.");
    }

    private Map<Long, String> storageLocationNames(Long userId) {
        return storageLocationService.findLocations(userId).stream()
                .collect(Collectors.toMap(StorageLocation::getStorageLocationId, StorageLocation::getName));
    }

    private RecommendationView readView(Long userId, Recommendation recommendation) {
        Map<Long, String> storageNames = storageLocationNames(userId);
        List<RecommendedItem> items = new ArrayList<>();
        for (RecommendationItem item : recommendationDao
                .findItemsByRecommendationIdAndUserId(recommendation.getRecommendationId(), userId)) {
            Clothes clothes;
            try {
                clothes = clothesService.findOwned(userId, item.getClothesId());
            } catch (BusinessException exception) {
                if (exception.getErrorCode() != ErrorCode.CLOTHES_NOT_FOUND) throw exception;
                items.add(new RecommendedItem(item.getClothesId(), "삭제된 옷", null, null, item.getRole(),
                        item.getReason(), null, "지정 없음"));
                continue;
            }
            items.add(new RecommendedItem(clothes.getClothesId(), clothes.getName(), clothes.getCategory(),
                    clothesService.displayPhotoUrl(clothes), item.getRole(), item.getReason(), clothes.getStorageLocationId(),
                    storageNames.getOrDefault(clothes.getStorageLocationId(), "지정 없음")));
        }
        return new RecommendationView(recommendation.getRecommendationId(), recommendation.getRecommendDate(),
                recommendation.getSituation(), recommendation.isUnwell(), recommendation.getReason(),
                recommendation.getCreatedAt(), List.copyOf(items), recommendationDao
                        .findWeathersByRecommendationIdAndUserId(recommendation.getRecommendationId(), userId));
    }
}
