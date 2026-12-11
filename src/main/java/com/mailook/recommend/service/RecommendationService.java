package com.mailook.recommend.service;

import com.mailook.recommend.dto.TemperatureSelection;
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
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import lombok.AllArgsConstructor;
import lombok.Getter;

import com.mailook.ai.recommend.LlmRecommender;
import com.mailook.ai.recommend.dto.BringReason;
import com.mailook.ai.recommend.dto.OutfitExplanation;
import com.mailook.ai.recommend.dto.OutfitSelection;
import com.mailook.ai.recommend.RecommendDecisionChat;
import com.mailook.ai.recommend.dto.PlaceStay;
import com.mailook.ai.recommend.dto.TemperatureChoicePrompt;
import com.mailook.closet.entity.Clothes;
import com.mailook.closet.entity.StorageLocation;
import com.mailook.closet.enums.ClothesCategory;
import com.mailook.closet.enums.OccasionTag;
import com.mailook.closet.enums.SeasonUse;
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
import com.mailook.recommend.dto.BringItemData;
import com.mailook.recommend.dto.SelectedClothes;
import com.mailook.recommend.dto.SuggestedItems;
import com.mailook.recommend.dto.RecommendationOptions;
import com.mailook.recommend.dto.RecommendationView;
import com.mailook.recommend.dto.RecommendationWearRequest;
import com.mailook.recommend.dto.RecommendedItem;
import com.mailook.recommend.entity.Recommendation;
import com.mailook.recommend.entity.RecommendationItem;
import com.mailook.recommend.entity.RecommendationWeather;
import com.mailook.recommend.enums.ItemRole;
import com.mailook.recommend.dto.RecommendationData;
import com.mailook.recommend.enums.SeasonGroup;
import com.mailook.recommend.dto.ValidatedOutfit;
import com.mailook.user.entity.UserSetting;
import com.mailook.user.service.UserSettingService;
import com.mailook.user.enums.InnerOwnership;
import com.mailook.user.enums.WarmthStyle;
import com.mailook.warmth.dto.WarmthResult;
import com.mailook.warmth.service.InnerClo;
import com.mailook.wear.enums.InnerLevel;
import com.mailook.warmth.service.WarmthCalculator;
import com.mailook.wear.dto.WearRecordClothesItem;
import com.mailook.wear.dto.WearRecordResponse;
import com.mailook.wear.dto.WearRecordSaveResponse;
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
    // 따뜻한 정도 1단계의 clo. 프런트 utils/warmth.js의 levelToClo(1)과 같은 값이다.
    // LLM 조합이 가장 잘 맞는 일반 코디와 이만큼 안이면 채택한다. 새 허용치를 만들지 않고 화면 단계를 그대로 쓴다.
    private static final double WARMTH_STEP_CLO = 0.08;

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

    // 오늘 화면을 열 때는 저장된 최신 추천만 읽는다. 없으면 null이며 LLM을 호출하지 않는다.
    public RecommendationView getTodayRecommendation(Long userId) {
        Recommendation saved = recommendationDao.findLatestByUserIdAndRecommendDate(userId, LocalDate.now(SEOUL));
        return saved == null ? null : readView(userId, saved);
    }

    // 새 추천과 미리 만드는 다음 날 추천은 같은 생성 흐름을 사용한다. 기존 추천을 수정하지 않는다.
    // [2026-12-11] 추천 날짜를 받는다. 화면에서 만드는 추천은 오늘 날짜를 넘긴다.
    public RecommendationView createRecommendation(Long userId, LocalDate date, RecommendationOptions options) {
        requireNotWorn(userId, date);
        return generate(userId, date, options, List.of());
    }

    // [2026-12-11] 피드백 저장 뒤 다음 날 추천을 미리 만든다. 아침에 열면 조회만 남아 기다리지 않는다.
    // 지난 날짜이거나, 그날 추천·착용 기록이 이미 있으면 만들지 않는다(피드백을 다음 날 늦게 쓴 경우 등).
    // 몸 상태는 사용자 설정을 그대로 쓴다(끌 때까지 유지되고 다음 날 아침에 다시 묻는다). 상황은 장소로 정한다.
    // 당일 아침에 몸 상태나 상황을 바꾸면 화면의 '상황이 바뀌었어요' 흐름으로 다시 추천한다.
    public void prepareRecommendation(Long userId, LocalDate date) {
        if (date.isBefore(LocalDate.now(SEOUL))) return;
        if (recommendationDao.findLatestByUserIdAndRecommendDate(userId, date) != null) return;
        if (wearRecordService.exists(userId, date)) return;
        generate(userId, date, new RecommendationOptions(null, null, null), List.of());
    }

    // 본인의 이전 추천을 확인한 뒤, 입는 옷의 구성이 달라진 새 버전을 만든다.
    public RecommendationView regenerateRecommendation(Long userId, Long recommendationId) {
        Recommendation previous = recommendationDao.findByIdAndUserId(recommendationId, userId);
        if (previous == null) throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, null);
        if (!LocalDate.now(SEOUL).equals(previous.getRecommendDate())) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "오늘 추천만 다른 조합으로 바꿀 수 있습니다.", null);
        }
        requireNotWorn(userId, previous.getRecommendDate());
        List<Long> previousWearIds = recommendationDao
                .findItemsByRecommendationIdAndUserId(recommendationId, userId).stream()
                .filter(item -> item.getRole() == ItemRole.WEAR).map(RecommendationItem::getClothesId).toList();
        return generate(userId, previous.getRecommendDate(),
                new RecommendationOptions(previous.getSituation(), previous.isUnwell(), null), previousWearIds);
    }

    // "이걸로 입을게요". 오늘 본인 추천을 착용 기록으로 저장한다. 그 뒤로 그날 추천은 새로 만들지 않는다.
    // 여러 버전 중 고른 버전을 가리킨다. clothesIds를 비우면 그 추천의 입는 옷(WEAR)을 그대로 쓴다.
    public WearRecordSaveResponse acceptRecommendation(Long userId, Long recommendationId,
            RecommendationWearRequest request) {
        Recommendation recommendation = recommendationDao.findByIdAndUserId(recommendationId, userId);
        if (recommendation == null) throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, null);
        if (!LocalDate.now(SEOUL).equals(recommendation.getRecommendDate())) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "오늘 추천만 입을 옷으로 고를 수 있습니다.", null);
        }
        boolean swapped = request != null && request.getClothesIds() != null && !request.getClothesIds().isEmpty();
        List<Long> clothesIds = swapped ? request.getClothesIds()
                : recommendationDao.findItemsByRecommendationIdAndUserId(recommendationId, userId).stream()
                        .filter(item -> item.getRole() == ItemRole.WEAR).map(RecommendationItem::getClothesId).toList();
        // 내의 단계를 보내지 않으면 추천이 안내한 단계를 그대로 기록한다(피드백의 clo 계산이 이 값을 쓴다).
        InnerLevel innerTop = request == null || request.getInnerTopLevel() == null
                ? orNone(recommendation.getInnerTopLevel()) : request.getInnerTopLevel();
        InnerLevel innerBottom = request == null || request.getInnerBottomLevel() == null
                ? orNone(recommendation.getInnerBottomLevel()) : request.getInnerBottomLevel();
        return wearRecordService.saveFromRecommendation(userId, recommendationId, recommendation.getSituation(),
                clothesIds, innerTop, innerBottom);
    }

    // 내의 컬럼을 넣기 전에 만든 추천은 값이 없으므로 입지 않음으로 본다.
    private static InnerLevel orNone(InnerLevel level) {
        return level == null ? InnerLevel.NONE : level;
    }

    // 바꾸기(REQ-411). 추천의 입는 옷 한 자리에 대신 입을 수 있는 옷을 보온력이 원래 옷과 가까운 순으로 돌려준다.
    // 같은 분류, 지금 꺼내 둔 옷, 추천 기준 계절에 맞는 계절 용도, 나머지 입는 옷과 다른 묶음만 고른다. 묶음은 한 벌만 보인다.
    // 추천은 고치지 않는다. 바꾼 조합은 "이걸로 입을게요"에 clothesIds로 보내 착용 기록에만 남긴다.
    // 계산·LLM 호출 없이 코드 규칙으로만 고른다. 겹쳐 입은 상의를 바꿀 때 어울림은 사용자가 판단한다.
    public List<RecommendedItem> findAlternatives(Long userId, Long recommendationId, Long clothesId) {
        Recommendation recommendation = recommendationDao.findByIdAndUserId(recommendationId, userId);
        if (recommendation == null) throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, null);
        if (!LocalDate.now(SEOUL).equals(recommendation.getRecommendDate())) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "오늘 추천만 바꿀 수 있습니다.", null);
        }
        List<Long> wearIds = recommendationDao.findItemsByRecommendationIdAndUserId(recommendationId, userId).stream()
                .filter(item -> item.getRole() == ItemRole.WEAR).map(RecommendationItem::getClothesId).toList();
        if (!wearIds.contains(clothesId)) {
            throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "이 추천에서 입는 옷이 아닙니다.", null);
        }
        Clothes target = clothesService.findOwned(userId, clothesId);
        Set<Long> otherGroups = new java.util.HashSet<>();
        for (Long id : wearIds) {
            if (id.equals(clothesId)) continue;
            try {
                otherGroups.add(groupId(clothesService.findOwned(userId, id)));
            } catch (BusinessException exception) {
                if (exception.getErrorCode() != ErrorCode.CLOTHES_NOT_FOUND) throw exception;
            }
        }
        SeasonGroup season = decidingSeason(userId, recommendationId);
        double targetClo = target.getClo() == null ? 0 : target.getClo().doubleValue();
        Map<Long, Clothes> byGroup = new LinkedHashMap<>();
        clothesService.findAll(userId, target.getCategory(), StorageStatus.AVAILABLE, Integer.MAX_VALUE, 0).stream()
                .filter(item -> item.getClo() != null)
                .filter(item -> !groupId(item).equals(groupId(target)) && !otherGroups.contains(groupId(item)))
                .filter(item -> seasonAllowed(item, season))
                .filter(item -> !RuleRecommender.isHomeOnly(clothesService.findTags(item)))
                .sorted(Comparator.comparingDouble((Clothes item) -> Math.abs(item.getClo().doubleValue() - targetClo))
                        .thenComparing(Clothes::getClothesId))
                .forEach(item -> byGroup.putIfAbsent(groupId(item), item));
        Map<Long, String> storageNames = storageLocationNames(userId);
        return byGroup.values().stream()
                .map(item -> new RecommendedItem(item.getClothesId(), item.getName(), item.getCategory(),
                        item.getClo(), item.getSeasonUse(), clothesService.displayPhotoUrl(item), ItemRole.WEAR, null, item.getStorageLocationId(),
                        storageNames.getOrDefault(item.getStorageLocationId(), "지정 없음")))
                .toList();
    }

    // 저장된 추천의 기준 시점 체감으로 계절을 다시 구한다. 날씨를 못 찾으면 null이다.
    private SeasonGroup decidingSeason(Long userId, Long recommendationId) {
        return recommendationDao.findWeathersByRecommendationIdAndUserId(recommendationId, userId).stream()
                .filter(RecommendationWeather::isDeciding)
                .filter(weather -> weather.getWeatherSnapshotId() != null)
                .findFirst()
                .map(weather -> weatherService.findById(weather.getWeatherSnapshotId()))
                .map(snapshot -> ruleRecommender.classifySeason(snapshot.getFeelsLike()))
                .orElse(null);
    }

    // 계절을 모르면 일반 용도만 보여 준다(여름용·방한용을 잘못 권하지 않게).
    private boolean seasonAllowed(Clothes item, SeasonGroup season) {
        if (season == null) return item.getSeasonUse() == null || item.getSeasonUse() == SeasonUse.NORMAL;
        return RuleRecommender.isSeasonAllowed(item, season);
    }

    // 그날 착용 기록이 있으면(추천을 골랐거나 직접 기록한 날) 그날 추천은 확정이라 새로 만들지 않는다.
    private void requireNotWorn(Long userId, LocalDate date) {
        if (wearRecordService.exists(userId, date)) {
            throw new BusinessException(ErrorCode.CONFLICT, "오늘 입을 옷을 이미 골랐어요. 오늘 추천은 더 만들지 않습니다.", null);
        }
    }

    private RecommendationView generate(Long userId, LocalDate date, RecommendationOptions options,
            List<Long> previousWearIds) {
        RecommendationContext context = collectContext(userId, date, options);
        CalculatedOutfit selected = selectOutfit(context, previousWearIds);
        // [2026-12-10] 입기로 한 옷 전체를 넘겨, 챙겨 가면 좋은 것 후보에서 코드로 뺀다(전: 상의·아우터만).
        List<SelectedClothes> selectedWear = selected.getOutfit().getWear().stream()
                .map(item -> new SelectedClothes(item.getClothesId(), item.getSameGroupId(),
                        item.getCategory(), item.getSubType(), item.getClo()))
                .toList();
        BringItemData bringItemData = bringItemService.prepare(
                context.getData().getRoute(), context.getData().getMoments(), context.getSnapshots(),
                context.getData().getMomentSeasons(), context.getSituation(), selectedWear);
        // 설명과 선택형 아이템 추천은 서로의 결과가 필요 없어 같이 진행한다. 아이템 추천은 실패해도 빈 목록을 돌려준다.
        CompletableFuture<SuggestedItems> suggestionsFuture = CompletableFuture
                .supplyAsync(() -> bringItemService.recommendSuggestedItems(userId, bringItemData));
        OutfitExplanation explanation = llmRecommender.explain(context.getData(), context.getSituation(),
                context.getSnapshots(), selected.getOutfit(), selected.getWarmth(),
                selected.getInnerTopLevel(), selected.getInnerBottomLevel());
        SuggestedItems suggestions = suggestionsFuture.join();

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
                view.getItems().stream().filter(item -> item.getRole() == ItemRole.BRING).toList());
        return view;
    }

    // 기존 디버그 컨트롤러의 호출 형태를 유지한다. 좌표·보정값·옷 보온력은 서버 데이터로 정한다.
    public RecommendationData collectRecommendationData(Long userId, int nx, int ny, LocalDateTime forecastAt,
            List<Double> outfitClos, List<Double> innerClos, List<Double> indoorTemps,
            double coldOffset, double heatOffset, boolean unwell) {
        return collectContext(userId, LocalDate.now(SEOUL), new RecommendationOptions(null, unwell, null)).getData();
    }

    @Getter
    @AllArgsConstructor
    private static class RecommendationContext {
        private final RecommendationData data;
        private final Situation situation;
        private final Map<Integer, WeatherSnapshot> snapshots;
        private final List<Double> indoorTemps;
        // 묶음 ID별 바꾸기로 빠진 횟수
        private final Map<Long, Integer> swappedOut;
        // 고를 수 있는 내의 상의·하의 단계
        private final List<InnerLevel> innerTopOptions;
        private final List<InnerLevel> innerBottomOptions;
    }

    private RecommendationContext collectContext(Long userId, LocalDate date, RecommendationOptions options) {
        if (options == null) options = new RecommendationOptions(null, null, null);
        // 빈 목록은 기존처럼 요일 기본 동선을 사용하고, 선택한 장소는 요일과 관계없이 조회한다.
        List<Long> todayPlaceIds = options.getTodayPlaceIds();
        if (todayPlaceIds != null && todayPlaceIds.isEmpty()) todayPlaceIds = null;
        TodayRoute route = selectRoute(routeService.getDayRoute(userId, date, todayPlaceIds), todayPlaceIds);
        Pupdate departure = route.places().getFirst();
        List<Pupdate> destinations = route.places().stream()
                .filter(place -> place.getPlaceType() == PlaceType.ACTIVITY).toList();
        if (departure.getDepartTime() == null || destinations.stream().anyMatch(place -> place.getArriveTime() == null)) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "출발 시각과 각 목적지의 도착 시각이 필요합니다.", null);
        }
        UserSetting settings = userSettingService.getSetting(userId);
        Preference preference = preferenceService.getPreference(userId);
        boolean unwell = options.getUnwell() != null ? options.getUnwell() : settings != null && settings.isUnwell();
        Situation situation = options.getSituation() != null ? options.getSituation() : inferSituation(destinations);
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
        TemperatureSelection selection = ruleRecommender.selectTemperature(moments);
        List<Feedback> feedbacks = selection.isRequiresLlmChoice()
                ? feedbackService.getRecommendationFeedback(userId) : List.of();

        // 아직 옷을 고르기 전이므로 필요한 보온력만 준비한다. 실제 조합 보온력은 선택 후 다시 계산한다.
        WarmthResult target = warmthCalculator.calcOutfitWarmth(List.of(), List.of(), moments, indoorTemps,
                preference.getColdOffset(), preference.getHeatOffset(), unwell);
        var activeTraits = preferenceService.getActiveTraits(userId);
        TemperatureChoicePrompt temperaturePrompt = selection.isRequiresLlmChoice()
                ? new TemperatureChoicePrompt(moments, destinations.stream().map(this::placeStay).toList(),
                        target.isLargeTempRange(), feedbacks, settings, preference, activeTraits)
                : null;
        // 기준 시점 판단 → 계절·옷 후보 필터링 → 레이어링 판단 순서로 진행한다.
        var temperatureChoice = temperaturePrompt == null ? null : recommendDecisionChat.chooseTemperature(temperaturePrompt);
        // [2026-12-11] 홈웨어(집 태그만 있는 옷)는 밖에 입고 나갈 옷이 아니라 후보에서 뺀다.
        List<Clothes> clothes = new ArrayList<>();
        Map<Long, List<OccasionTag>> tags = new HashMap<>();
        for (Clothes item : clothesService.findAll(userId, null, StorageStatus.AVAILABLE, Integer.MAX_VALUE, 0)) {
            List<OccasionTag> itemTags = clothesService.findTags(item);
            if (RuleRecommender.isHomeOnly(itemTags)) continue;
            clothes.add(item);
            tags.put(item.getClothesId(), itemTags);
        }
        WearRecordResponse yesterday = wearRecordService.findByDate(userId, route.date().minusDays(1));
        RecommendationData data = ruleRecommender.prepare(route, firstSnapshot, moments, settings, unwell,
                target, preference, activeTraits, preferenceService.getTraits(userId, true),
                preferenceService.getHistories(userId, 20, 0), clothes, tags, yesterday,
                storageLocationNames(userId), feedbacks, selection, temperaturePrompt, temperatureChoice);
        List<Clothes> layeringClothes = data.getClothesByCategory().values().stream().flatMap(List::stream).toList();
        if (ruleRecommender.hasLayeringCandidates(layeringClothes)) {
            var layeringPairs = recommendDecisionChat.recommendLayeringPairs(layeringClothes, tags,
                    layeringWeather(data), pairs -> ruleRecommender.validateLayeringPairs(layeringClothes, pairs));
            data = data.withLayeringPairs(layeringPairs);
        }
        SeasonGroup season = data.getMomentSeasons().isEmpty() ? null : data.getMomentSeasons().getFirst().getSeasonGroup();
        WarmthStyle style = settings == null ? null : settings.getWarmthStyle();
        return new RecommendationContext(data, situation, snapshots, indoorTemps, swappedOutCounts(userId, clothes),
                innerOptions(settings == null ? null : settings.getInnerTop(), style, season),
                innerOptions(settings == null ? null : settings.getInnerBottom(), style, season));
    }

    // 고를 수 있는 내의 단계. 가진 내의(기본 설정) 안에서만 고르고, 봄·여름 기준이거나 겉옷을 두껍게 입는 편이면 입지 않는다.
    // 안에 껴입는 편이면 가진 단계 중에서 고르고(내의 먼저), 상관없음이면 입지 않음도 후보에 둔다.
    private List<InnerLevel> innerOptions(InnerOwnership owned, WarmthStyle style, SeasonGroup season) {
        if (season != SeasonGroup.AUTUMN_WINTER || style == WarmthStyle.OUTER_LAYER
                || owned == null || owned == InnerOwnership.NONE) {
            return List.of(InnerLevel.NONE);
        }
        List<InnerLevel> levels = new ArrayList<>();
        if (style != WarmthStyle.INNER_LAYER) levels.add(InnerLevel.NONE);
        if (owned == InnerOwnership.THIN || owned == InnerOwnership.BOTH) levels.add(InnerLevel.THIN);
        if (owned == InnerOwnership.THICK || owned == InnerOwnership.BOTH) levels.add(InnerLevel.THICK);
        return List.copyOf(levels);
    }

    // 바꾸기로 빠진 횟수(묶음 ID별). 승낙한 추천의 입는 옷(WEAR) 중 실제 착용 기록에 없던 옷을 센다.
    // 그 옷을 마지막으로 입은 날 이후만 세서, 다시 입으면 처음부터 센다. 범위는 착용 기록 목록과 같은 최근 3개월이다.
    // 다른 조합 보기·새로 추천받기로 고르지 않은 버전은 이유가 섞여 있어 세지 않는다. LLM에 사실로만 넘긴다.
    private Map<Long, Integer> swappedOutCounts(Long userId, List<Clothes> clothes) {
        List<WearRecordResponse> records = wearRecordService.findHistory(userId);
        List<WearRecordResponse> accepted = records.stream()
                .filter(record -> record.getRecommendationId() != null).toList();
        if (accepted.isEmpty()) return Map.of();
        Map<Long, Long> groups = clothes.stream().collect(Collectors.toMap(Clothes::getClothesId, this::groupId));
        Map<Long, LocalDate> lastWorn = new HashMap<>();
        for (WearRecordResponse record : records) {
            for (WearRecordClothesItem item : record.getClothes()) {
                lastWorn.merge(groups.getOrDefault(item.getClothesId(), item.getClothesId()), record.getWornDate(),
                        (saved, next) -> saved.isAfter(next) ? saved : next);
            }
        }
        Map<Long, List<Long>> recommendedWear = new HashMap<>();
        for (RecommendationItem item : recommendationDao.findWearItemsByRecommendationIds(userId,
                accepted.stream().map(WearRecordResponse::getRecommendationId).distinct().toList())) {
            recommendedWear.computeIfAbsent(item.getRecommendationId(), key -> new ArrayList<>()).add(item.getClothesId());
        }
        Map<Long, Integer> counts = new HashMap<>();
        for (WearRecordResponse record : accepted) {
            Set<Long> worn = record.getClothes().stream()
                    .map(item -> groups.getOrDefault(item.getClothesId(), item.getClothesId()))
                    .collect(Collectors.toSet());
            for (Long clothesId : recommendedWear.getOrDefault(record.getRecommendationId(), List.of())) {
                Long group = groups.getOrDefault(clothesId, clothesId);
                LocalDate last = lastWorn.get(group);
                if (worn.contains(group) || (last != null && !record.getWornDate().isAfter(last))) continue;
                counts.merge(group, 1, Integer::sum);
            }
        }
        return counts;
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

    @Getter
    @AllArgsConstructor
    private static class CalculatedOutfit {
        private final ValidatedOutfit outfit;
        private final WarmthResult warmth;
        private final InnerLevel innerTopLevel;
        private final InnerLevel innerBottomLevel;
    }

    private CalculatedOutfit selectOutfit(RecommendationContext context, List<Long> previousWearIds) {
        if (ruleRecommender.ordinaryOutfits(context.getData()).findAny().isEmpty()) {
            throw new BusinessException(ErrorCode.CONFLICT, "추천할 상의·하의 또는 원피스가 부족합니다.", null);
        }
        Set<Long> previous = previousWearIds.stream().map(id -> {
            try {
                return groupId(clothesService.findOwned(context.getData().getPreference().getUserId(), id));
            } catch (BusinessException exception) {
                if (exception.getErrorCode() != ErrorCode.CLOTHES_NOT_FOUND) throw exception;
                return id;
            }
        }).collect(Collectors.toSet());
        Comparator<CalculatedOutfit> suitability = Comparator.comparingDouble(this::warmthDifference)
                .thenComparing(candidate -> !candidate.getWarmth().isIndoorOk());
        // 일반 코디는 고를 수 있는 내의 단계 조합까지 모두 계산해 가장 잘 맞는 것을 고른다.
        CalculatedOutfit fallback = ruleRecommender.ordinaryOutfits(context.getData())
                .filter(outfit -> differsFrom(outfit, previous))
                .flatMap(outfit -> context.getInnerTopOptions().stream()
                        .flatMap(top -> context.getInnerBottomOptions().stream()
                                .map(bottom -> calculate(context, outfit, top, bottom))))
                .min(suitability).orElse(null);
        String correction = "";
        for (int attempt = 0; attempt < MAX_OUTFIT_ATTEMPTS; attempt++) {
            try {
                OutfitSelection proposed = llmRecommender.recommendOutfit(context.getData(), context.getSituation(),
                        context.getSnapshots(), previousWearIds, correction, context.getSwappedOut(),
                        context.getInnerTopOptions(), context.getInnerBottomOptions());
                InnerLevel innerTop = innerChoice(proposed.getInnerTopLevel(), context.getInnerTopOptions(), "상의");
                InnerLevel innerBottom = innerChoice(proposed.getInnerBottomLevel(), context.getInnerBottomOptions(), "하의");
                ValidatedOutfit outfit = ruleRecommender.validateOutfit(context.getData(), proposed.getWearClothesIds(),
                        proposed.getBringClothesIds(), proposed.getLayeringPairs());
                if (!differsFrom(outfit, previous)) {
                    throw new IllegalArgumentException("이전 추천과 입는 옷이 같습니다. 다른 구성을 선택하세요.");
                }
                CalculatedOutfit calculated = calculate(context, outfit, innerTop, innerBottom);
                // 가장 잘 맞는 일반 코디와 같은 계산으로 비교해, 따뜻한 정도 1단계 안이면 채택한다.
                // 차이는 절댓값이라 더 따뜻한 쪽(+1단계)과 덜 따뜻한 쪽(-1단계) 모두 해당한다.
                if (fallback == null || isWithinStep(calculated, fallback)) {
                    log.info("[코디 선택] LLM 조합 채택 attempt={}, diff={}, bestDiff={}", attempt + 1,
                            round(warmthDifference(calculated)), fallback == null ? null : round(warmthDifference(fallback)));
                    return calculated;
                }
                log.info("[코디 선택] LLM 조합 보온 차이 초과 attempt={}, diff={}, bestDiff={}", attempt + 1,
                        round(warmthDifference(calculated)), round(warmthDifference(fallback)));
                correction = "서버 계산: 선택한 조합 clo=%.2f, 기준 시점 필요 보온력과의 차이=%.2f, 실내 적합=%s. "
                        .formatted(calculated.getWarmth().getOutfitClo(), warmthDifference(calculated),
                                calculated.getWarmth().isIndoorOk())
                        + "가장 잘 맞는 조합보다 따뜻한 정도 1단계(%.2f clo) 넘게 벗어납니다. ".formatted(WARMTH_STEP_CLO)
                        + "필요 보온력에 더 가까운 조합을 다시 선택하고 실내 적합성도 참고하세요.";
            } catch (IllegalArgumentException exception) {
                log.info("[코디 선택] LLM 조합 검증 실패 attempt={}, reason={}", attempt + 1, exception.getMessage());
                correction = exception.getMessage();
            } catch (BusinessException exception) {
                log.warn("최종 옷 선택 실패로 일반 코디를 사용합니다. code={}", exception.getErrorCode());
                break;
            }
        }
        if (fallback != null) {
            log.info("[코디 선택] LLM 조합을 채택하지 못해 일반 코디를 사용합니다. bestDiff={}", round(warmthDifference(fallback)));
            return fallback;
        }
        throw new BusinessException(ErrorCode.CONFLICT,
                previous.isEmpty() ? "추천할 상의·하의 또는 원피스가 부족합니다." : "다른 코디를 만들 수 있는 옷이 부족합니다.", null);
    }

    // LLM이 고른 내의 단계를 확인한다. 비어 있으면 입지 않음, 후보에 없으면 다시 고르게 한다.
    private InnerLevel innerChoice(InnerLevel chosen, List<InnerLevel> options, String part) {
        InnerLevel level = chosen == null ? InnerLevel.NONE : chosen;
        if (!options.contains(level)) {
            throw new IllegalArgumentException("내의 %s 단계는 innerOptions %s 안에서 고르세요.".formatted(part, options));
        }
        return level;
    }

    // 가장 잘 맞는 조합보다 보온 차이가 1단계 넘게 크지 않은지. 실내 적합은 가장 잘 맞는 조합이 실내에 맞을 때만 따진다.
    private boolean isWithinStep(CalculatedOutfit calculated, CalculatedOutfit best) {
        if (warmthDifference(calculated) > warmthDifference(best) + WARMTH_STEP_CLO + 1e-9) return false;
        return calculated.getWarmth().isIndoorOk() || !best.getWarmth().isIndoorOk();
    }

    private double round(double value) {
        return Math.round(value * 100) / 100.0;
    }

    // 레이어링 판단에 넘길 기준 시점 날씨. 이미 계산한 값만 담는다.
    private Map<String, Object> layeringWeather(RecommendationData data) {
        OutdoorMoment deciding = data.getTemperatureSelection().getCandidates().getFirst();
        Map<String, Object> weather = new LinkedHashMap<>();
        weather.put("season", data.getMomentSeasons().isEmpty()
                ? null : data.getMomentSeasons().getFirst().getSeasonGroup());
        weather.put("feelsLike", deciding.getFeelsLike());
        data.getWarmth().getMoments().stream().filter(moment -> moment.getSeq() == deciding.getSeq()).findFirst()
                .ifPresent(moment -> weather.put("requiredClo", moment.getRequiredClo()));
        weather.put("largeTempRange", data.isLargeTempRange());
        return weather;
    }

    private boolean differsFrom(ValidatedOutfit outfit, Set<Long> previousWearIds) {
        return previousWearIds.isEmpty() || !outfit.getWear().stream().map(this::groupId)
                .collect(Collectors.toSet()).equals(previousWearIds);
    }

    private Long groupId(Clothes item) {
        return item.getSameGroupId() == null ? item.getClothesId() : item.getSameGroupId();
    }

    // 내의 단계의 기준 clo를 입는 옷과 아우터·액세서리를 뺀 목록 양쪽에 더한다. 피드백·체질 정리와 같은 상수(InnerClo)다.
    private CalculatedOutfit calculate(RecommendationContext context, ValidatedOutfit outfit,
            InnerLevel innerTop, InnerLevel innerBottom) {
        List<Double> wearClos = new ArrayList<>(outfit.getWear().stream().map(item -> item.getClo().doubleValue()).toList());
        List<Double> innerClos = new ArrayList<>(outfit.getWear().stream()
                .filter(item -> item.getCategory() != ClothesCategory.OUTER
                        && item.getCategory() != ClothesCategory.ACCESSORY)
                .map(item -> item.getClo().doubleValue()).toList());
        InnerClo.append(wearClos, innerTop, innerBottom);
        InnerClo.append(innerClos, innerTop, innerBottom);
        RecommendationData data = context.getData();
        WarmthResult warmth = warmthCalculator.calcOutfitWarmth(wearClos, innerClos, data.getMoments(),
                context.getIndoorTemps(), data.getPreference().getColdOffset(), data.getPreference().getHeatOffset(), data.isUnwell());
        int decidingSeq = data.getTemperatureSelection().getCandidates().getFirst().getSeq();
        warmth.getMoments().forEach(moment -> moment.setDeciding(moment.getSeq() == decidingSeq));
        return new CalculatedOutfit(outfit, warmth, innerTop, innerBottom);
    }

    private double warmthDifference(CalculatedOutfit calculated) {
        return calculated.getWarmth().getMoments().stream().filter(moment -> moment.isDeciding())
                .mapToDouble(moment -> Math.abs(moment.getDiff())).findFirst().orElseThrow();
    }

    private Recommendation save(Long userId, RecommendationContext context, CalculatedOutfit selected,
            OutfitExplanation explanation) {
        // 생성 중 옷이 삭제되거나 보관 상태·보온력이 바뀌었다면 오래된 결과를 저장하지 않는다.
        Stream.concat(selected.getOutfit().getWear().stream(), selected.getOutfit().getBring().stream()).forEach(item -> {
            Clothes current = clothesService.findOwned(userId, item.getClothesId());
            if (current.getStorageStatus() != StorageStatus.AVAILABLE
                    || !java.util.Objects.equals(current.getClo(), item.getClo())) {
                throw new BusinessException(ErrorCode.CONFLICT, "옷장 정보가 바뀌어 다시 추천을 받아야 합니다.", null);
            }
        });
        Recommendation recommendation = new Recommendation();
        recommendation.setUserId(userId);
        recommendation.setRecommendDate(context.getData().getRoute().date());
        recommendation.setSituation(context.getSituation());
        recommendation.setUnwell(context.getData().isUnwell());
        recommendation.setReason(explanation.getReason());
        recommendation.setInnerTopLevel(selected.getInnerTopLevel());
        recommendation.setInnerBottomLevel(selected.getInnerBottomLevel());
        requireInserted(recommendationDao.insertRecommendation(recommendation));
        if (recommendation.getRecommendationId() == null) throw new IllegalStateException("추천 저장 ID가 없습니다.");
        for (Clothes item : selected.getOutfit().getWear()) {
            saveItem(recommendation.getRecommendationId(), item.getClothesId(), ItemRole.WEAR, null);
        }
        // [2026-12-11] 조합의 챙겨 갈 것은 코디 설명 LLM이 쓴 이유를 함께 저장한다. 없으면 null(화면이 기본 문구).
        Map<Long, String> bringReasons = explanation.getBringReasons().stream()
                .collect(Collectors.toMap(BringReason::getClothesId, BringReason::getReason, (first, second) -> first));
        for (Clothes item : selected.getOutfit().getBring()) {
            saveItem(recommendation.getRecommendationId(), item.getClothesId(), ItemRole.BRING,
                    bringReasons.get(item.getClothesId()));
        }
        for (OutdoorMoment moment : context.getData().getMoments()) {
            var calculated = selected.getWarmth().getMoments().stream()
                    .filter(value -> value.getSeq() == moment.getSeq()).findFirst().orElseThrow();
            RecommendationWeather weather = new RecommendationWeather();
            weather.setRecommendationId(recommendation.getRecommendationId());
            weather.setSeq(moment.getSeq());
            weather.setMoment(moment.getMoment());
            weather.setPlaceId(moment.getPlaceId());
            weather.setWeatherSnapshotId(context.getSnapshots().get(moment.getSeq()).getWeatherSnapshotId());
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
                items.add(new RecommendedItem(item.getClothesId(), "삭제된 옷", null, null, null, null, item.getRole(),
                        item.getReason(), null, "지정 없음"));
                continue;
            }
            items.add(new RecommendedItem(clothes.getClothesId(), clothes.getName(), clothes.getCategory(),
                    clothes.getClo(), clothes.getSeasonUse(), clothesService.displayPhotoUrl(clothes), item.getRole(), item.getReason(), clothes.getStorageLocationId(),
                    storageNames.getOrDefault(clothes.getStorageLocationId(), "지정 없음")));
        }
        return new RecommendationView(recommendation.getRecommendationId(), recommendation.getRecommendDate(),
                recommendation.getSituation(), recommendation.isUnwell(),
                orNone(recommendation.getInnerTopLevel()), orNone(recommendation.getInnerBottomLevel()),
                recommendation.getReason(),
                recommendation.getCreatedAt(), List.copyOf(items), recommendationDao
                        .findWeathersByRecommendationIdAndUserId(recommendation.getRecommendationId(), userId));
    }
}
