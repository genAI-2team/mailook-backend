package com.mailook.preference.service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.mailook.ai.preference.PreferenceSummaryCaller;
import com.mailook.feedback.dao.FeedbackDao;
import com.mailook.feedback.entity.Feedback;
import com.mailook.feedback.enums.WeatherFactor;
import com.mailook.feedback.service.DeviationCalculator;
import com.mailook.warmth.service.InnerClo;
import com.mailook.warmth.service.WarmthCalculator;
import com.mailook.wear.entity.WearRecord;
import com.mailook.wear.service.WearRecordService;
import com.mailook.weather.service.WeatherService;
import com.mailook.preference.dao.PreferenceDao;
import com.mailook.preference.dao.PreferenceHistoryDao;
import com.mailook.preference.dao.PreferenceTraitDao;
import com.mailook.preference.dto.SummaryChoice;
import com.mailook.preference.dto.SummaryFeedback;
import com.mailook.preference.dto.SummaryItem;
import com.mailook.preference.dto.SummaryState;
import com.mailook.preference.dto.SummaryTrait;
import com.mailook.preference.entity.Preference;
import com.mailook.preference.entity.PreferenceTrait;
import com.mailook.weather.entity.WeatherSnapshot;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.retry.TransientAiException;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.web.client.ResourceAccessException;

// 요약 흐름과 근거 모으기. 저장은 PreferenceSummaryWriter.
@Service
@Slf4j
public class PreferenceSummaryService {

    private static final int COUNT_WITHIN_DAYS = 21;
    // 21일 × 하루 1건 = 21건이라 후보 범위는 잘리지 않음
    private static final int MAX_INPUT_FEEDBACKS = 30;
    private static final int OFFSET_WINDOW = 5;
    private static final int FACTOR_MIN = 3;
    private static final int MAX_ATTEMPTS = 3;
    private static final long[] RETRY_DELAYS_MILLIS = {5_000, 15_000};

    private final PreferenceDao preferenceDao;
    private final PreferenceHistoryDao preferenceHistoryDao;
    private final PreferenceTraitDao preferenceTraitDao;
    private final FeedbackDao feedbackDao;
    private final PreferenceSummaryCaller caller;
    private final DeviationCalculator deviationCalculator;
    private final WarmthCalculator warmthCalculator;
    private final PreferenceSummaryWriter writer;
    private final WearRecordService wearRecordService;
    private final WeatherService weatherService;

    public PreferenceSummaryService(PreferenceDao preferenceDao, PreferenceHistoryDao preferenceHistoryDao,
                                    PreferenceTraitDao preferenceTraitDao, FeedbackDao feedbackDao,
                                    PreferenceSummaryCaller caller, DeviationCalculator deviationCalculator,
                                    WarmthCalculator warmthCalculator, PreferenceSummaryWriter writer,
                                    WearRecordService wearRecordService, WeatherService weatherService) {
        this.preferenceDao = preferenceDao;
        this.preferenceHistoryDao = preferenceHistoryDao;
        this.preferenceTraitDao = preferenceTraitDao;
        this.feedbackDao = feedbackDao;
        this.caller = caller;
        this.deviationCalculator = deviationCalculator;
        this.warmthCalculator = warmthCalculator;
        this.writer = writer;
        this.wearRecordService = wearRecordService;
        this.weatherService = weatherService;
    }

    // 트랜잭션이 아니다. 읽기, 후보, LLM 호출은 여기서 하고 저장만 writer로 넘긴다.
    // [2026-12-11] 비동기는 FeedbackFollowUpService가 맡는다. 요약 뒤에 다음 날 추천을 이어 만들려고 이 메서드는 동기로 바꿨다.
    // 피드백 저장 응답은 여전히 이 호출을 기다리지 않는다.
    // 읽기부터 저장까지를 한 시도로 보고, 일시적 오류면 5초, 15초 뒤에 처음부터 다시 한다.
    public void summarize(Long userId) {
        if (userId == null) {
            return;
        }
        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            try {
                log.info("요약 시작 userId={} attempt={}/{}", userId, attempt, MAX_ATTEMPTS);
                // 저장할 내용이 없으면 끝내고, 저장 전 실패는 아래 catch로 올라간다.
                SummaryState state = loadInput(userId);
                if (state == null) {
                    return;
                }
                log.info("요약 후보 userId={} feedbacks={} traits={} items={}",
                        userId, state.getFeedbacks(), state.getTraits(), state.getItems());
                caller.complete(state);
                logDecisions(userId, state);
                log.info("요약 문장 기록 userId={} newTraits={} traitUpdates={}",
                        userId, state.getNewTraits(), state.getTraitUpdates());
                writer.apply(state);
                return;
            } catch (RuntimeException e) {
                // 네트워크·시간 초과, LLM 429·5xx, 저장 중 DB 오류만 다시 시도한다.
                boolean again = e instanceof TransientAiException
                        || e instanceof ResourceAccessException
                        || e instanceof DataAccessException;
                if (!again || attempt == MAX_ATTEMPTS) {
                    if (again) {
                        log.warn("요약 실패 userId={} error={}", userId, e.getClass().getSimpleName(), e);
                    } else {
                        log.warn("요약 중단 userId={} error={}", userId, e.getClass().getSimpleName(), e);
                    }
                    return;
                }
                log.info("요약 재시도 userId={} attempt={} waitMillis={}",
                        userId, attempt, RETRY_DELAYS_MILLIS[attempt - 1]);
                try {
                    Thread.sleep(RETRY_DELAYS_MILLIS[attempt - 1]);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("요약 재시도가 중단되었습니다.");
                }
            }
        }
    }

    // 성향, 피드백, 문장을 읽어 요약에 대한 입력을 만든다. 넘길 것이 없으면 null 처리.
    private SummaryState loadInput(Long userId) {
        Preference preference = preferenceDao.selectByUserId(userId);
        if (preference == null) {
            log.info("요약 입력 없음 userId={} reason=성향 없음", userId);
            return null;
        }
        LocalDateTime now = LocalDateTime.now();
        // 21일 전과 마지막 요약 시각 중 더 이른 쪽부터 읽는다. 요약 전이면 21일 전이다.
        LocalDateTime inputSince = now.minusDays(COUNT_WITHIN_DAYS);
        if (preference.getSummarizedAt() != null && preference.getSummarizedAt().isBefore(inputSince)) {
            inputSince = preference.getSummarizedAt();
        }
        List<Feedback> rows = feedbackDao.selectByUserSince(userId, inputSince, MAX_INPUT_FEEDBACKS);
        if (rows == null) {
            rows = List.of();
        }
        if (rows.size() == MAX_INPUT_FEEDBACKS) {
            log.warn("피드백 요약 입력이 상한 {}건에 걸렸습니다. userId={}", MAX_INPUT_FEEDBACKS, userId);
        }
        // 이번 시도에서만 쓴다. 재시도는 loadInput을 다시 호출하므로 맵도 새로 만든다.
        Map<Long, WeatherSnapshot> snapshots = new HashMap<>();
        Map<Long, List<Double>> outfitClos = new HashMap<>();
        List<SummaryFeedback> loaded = loadPromptFeedbacks(rows, snapshots);
        SummaryInputs.CountSince since = new SummaryInputs.CountSince(
                countSince(userId, "cold_offset", now),
                countSince(userId, "heat_offset", now),
                countSince(userId, "wind_sensitivity", now),
                countSince(userId, "humid_sensitivity", now),
                countSince(userId, "sun_sensitivity", now)
        );
        log.info("요약 집계 범위 userId={} inputSince={} feedbackRows={} coldSince={} heatSince={} windSince={} humidSince={} sunSince={}",
                userId, inputSince, rows.size(), since.cold(), since.heat(), since.wind(), since.humid(), since.sun());
        List<SummaryFeedback> feedbacks = SummaryInputs.prompt(loaded, preference.getSummarizedAt(), since);
        // 통과하지 못한 항목은 후보가 없다. 이번 요약에서 그 항목은 바뀌지 않는다.
        List<SummaryItem> items = new ArrayList<>();
        addItem(items, offsetItem(rows, "cold_offset", preference.getColdOffset(), since.cold(),
                snapshots, outfitClos));
        addItem(items, offsetItem(rows, "heat_offset", preference.getHeatOffset(), since.heat(),
                snapshots, outfitClos));
        addItem(items, sensitivityItem(rows, "wind_sensitivity", preference.getWindSensitivity(), since.wind(), WeatherFactor.WIND, snapshots));
        addItem(items, sensitivityItem(rows, "humid_sensitivity", preference.getHumidSensitivity(), since.humid(), WeatherFactor.HUMID, snapshots));
        addItem(items, sensitivityItem(rows, "sun_sensitivity", preference.getSunSensitivity(), since.sun(), WeatherFactor.SUN, snapshots));
        SummaryCandidates.preferSensitivity(items);
        for (SummaryItem item : items) {
            item.setLocked(locked(preference, item.getField()));
        }
        SummaryCandidates.keepLocked(items);

        if (items.isEmpty() && feedbacks.isEmpty()) {
            log.info("요약 입력 없음 userId={} reason=피드백과 후보 없음", userId);
            return null;
        }
        SummaryState state = new SummaryState();
        state.setUserId(userId);
        state.setItems(items);
        state.setFeedbacks(feedbacks);
        state.setTraits(toTraitPrompts(preferenceTraitDao.selectByUser(userId, true)));
        return state;
    }

    // LLM에 넘기기 위한 피드백 요약. 피드백 요약을 prompt 객체 형태로 수정한다.
    private List<SummaryFeedback> loadPromptFeedbacks(List<Feedback> rows, Map<Long, WeatherSnapshot> snapshots) {
        if (rows == null || rows.isEmpty()) {
            return List.of();
        }
        List<SummaryFeedback> loaded = new ArrayList<>();
        for (Feedback row : rows) {
            loaded.add(toPrompt(row, snapshots));
        }
        return loaded;
    }

    // 피드백과 체감온도를 LLM에 넘길 SummaryFeedback로 감싼다.
    private SummaryFeedback toPrompt(Feedback row, Map<Long, WeatherSnapshot> snapshots) {
        SummaryFeedback prompt = new SummaryFeedback();
        prompt.setFeedbackId(row.getFeedbackId());
        prompt.setPreference(row.getPreference());
        prompt.setSensation(row.getSensation());
        prompt.setCreatedAt(row.getCreatedAt());
        prompt.setBodyParts(row.getBodyParts());
        prompt.setWeatherFactors(row.getWeatherFactors());
        prompt.setDayContexts(row.getDayContexts());
        prompt.setMemo(row.getMemo());
        WeatherSnapshot snapshot = snapshot(row.getWeatherSnapshotId(), snapshots);
        if (snapshot != null) {
            prompt.setFeelsLike(snapshot.getFeelsLike());
        }
        return prompt;
    }

    private static void addItem(List<SummaryItem> items, SummaryItem item) {
        if (item != null) {
            items.add(item);
        }
    }

    // 사용자가 직접 바꾼 항목만 잠겨 있다.
    private static boolean locked(Preference preference, String field) {
        return switch (field) {
            case "cold_offset" -> preference.isColdOffsetLocked();
            case "heat_offset" -> preference.isHeatOffsetLocked();
            case "wind_sensitivity" -> preference.isWindLocked();
            case "humid_sensitivity" -> preference.isHumidLocked();
            case "sun_sensitivity" -> preference.isSunLocked();
            default -> false;
        };
    }

    // 통과한 추위·더위만 후보를 만든다. 3건 이상이면 중앙값으로 연다.
    private SummaryItem offsetItem(List<Feedback> rows, String field, int current, LocalDateTime since,
            Map<Long, WeatherSnapshot> snapshots, Map<Long, List<Double>> outfitClos) {
        String type = "cold_offset".equals(field) ? "COLD" : "HEAT";
        List<Feedback> matched = new ArrayList<>();
        List<Double> values = new ArrayList<>();
        for (Feedback row : rows) {
            if (row.getWeatherSnapshotId() == null || row.getCreatedAt() == null || row.getPreference() == null
                    || row.getWearRecordId() == null) {
                continue;
            }
            if (since != null && !row.getCreatedAt().isAfter(since)) {
                continue;
            }
            WeatherSnapshot snapshot = snapshot(row.getWeatherSnapshotId(), snapshots);
            if (snapshot == null || !SummaryInputs.inOffsetWindow(snapshot.getFeelsLike(), type)) {
                continue;
            }
            List<Double> clos = cachedOutfitClos(row.getUserId(), row.getWearRecordId(), outfitClos);
            if (clos.isEmpty()) {
                continue;
            }
            Double value = deviationCalculator.correction(
                    snapshot.getFeelsLike(), warmthCalculator.calcOutfitClo(clos), row.getPreference());
            if (value == null) {
                continue;
            }
            matched.add(row);
            values.add(value);
        }
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < matched.size(); i++) {
            order.add(i);
        }
        order.sort(Comparator.comparing((Integer i) -> matched.get(i).getCreatedAt()).reversed());
        if (order.size() > OFFSET_WINDOW) {
            order = new ArrayList<>(order.subList(0, OFFSET_WINDOW));
        }
        List<Double> recent = new ArrayList<>();
        List<Long> ids = new ArrayList<>();
        for (int index : order) {
            recent.add(values.get(index));
            ids.add(matched.get(index).getFeedbackId());
        }
        Integer median = deviationCalculator.targetOffset(recent);
        if (median == null) {
            return null;
        }
        return SummaryCandidates.offsetCandidates(field, current, median, ids,
                deviationCalculator.warmerCount(recent), deviationCalculator.lighterCount(recent));
    }

    // 통과한 민감도만 후보를 만든다. 코드 제안은 한 칸 위이고, 3이면 유지다.
    private SummaryItem sensitivityItem(List<Feedback> rows, String field, int current, LocalDateTime since,
            WeatherFactor factor, Map<Long, WeatherSnapshot> snapshots) {
        List<Feedback> matched = new ArrayList<>();
        for (Feedback row : rows) {
            if (row.getCreatedAt() == null || row.getWeatherSnapshotId() == null
                    || row.getWeatherFactors() == null || !row.getWeatherFactors().contains(factor)) {
                continue;
            }
            if (since != null && !row.getCreatedAt().isAfter(since)) {
                continue;
            }
            WeatherSnapshot snapshot = snapshot(row.getWeatherSnapshotId(), snapshots);
            if (snapshot == null || !SummaryInputs.inFactorWindow(snapshot.getFeelsLike(), factor)) {
                continue;
            }
            matched.add(row);
        }
        matched.sort(Comparator.comparing(Feedback::getCreatedAt).reversed());
        if (matched.size() < FACTOR_MIN) {
            return null;
        }
        if (matched.size() > OFFSET_WINDOW) {
            matched = new ArrayList<>(matched.subList(0, OFFSET_WINDOW));
        }
        List<Long> ids = new ArrayList<>();
        for (Feedback row : matched) {
            ids.add(row.getFeedbackId());
        }
        return SummaryCandidates.sensitivityCandidates(field, current, ids);
    }

    // preference_traits는 엔티티로 읽고, LLM에 넘길 때만 SummaryTrait로 감싼다.
    private List<SummaryTrait> toTraitPrompts(List<PreferenceTrait> traits) {
        if (traits == null || traits.isEmpty()) {
            return List.of();
        }
        List<SummaryTrait> prompts = new ArrayList<>();
        for (PreferenceTrait trait : traits) {
            SummaryTrait prompt = new SummaryTrait();
            prompt.setPreferenceTraitId(trait.getPreferenceTraitId());
            prompt.setContent(trait.getContent());
            prompt.setEvidenceCount(trait.getEvidenceCount());
            prompt.setRejected(trait.isRejected());
            prompts.add(prompt);
        }
        return prompts;
    }

    private WeatherSnapshot snapshot(Long weatherSnapshotId, Map<Long, WeatherSnapshot> snapshots) {
        if (weatherSnapshotId == null) {
            return null;
        }
        if (snapshots.containsKey(weatherSnapshotId)) {
            return snapshots.get(weatherSnapshotId);
        }
        // 날씨 스냅샷은 날씨 도메인이 읽는다.
        WeatherSnapshot snapshot = weatherService.findById(weatherSnapshotId);
        snapshots.put(weatherSnapshotId, snapshot);
        return snapshot;
    }

    // 같은 착용 기록의 옷 clo를 이번 요약 안에서 다시 읽지 않는다.
    // 본인 기록이 아니면 빈 목록이다. 옷 clo에 내의 단계 clo를 더한다.
    private List<Double> cachedOutfitClos(Long userId, Long wearRecordId, Map<Long, List<Double>> outfitClos) {
        if (outfitClos.containsKey(wearRecordId)) {
            return outfitClos.get(wearRecordId);
        }
        if (userId == null || wearRecordId == null) {
            outfitClos.put(wearRecordId, List.of());
            return List.of();
        }
        WearRecord wearRecord = wearRecordService.findOwned(userId, wearRecordId);
        if (wearRecord == null) {
            outfitClos.put(wearRecordId, List.of());
            return List.of();
        }
        List<Double> outfit = new ArrayList<>(wearRecordService.findClos(wearRecordId));
        InnerClo.append(outfit, wearRecord.getInnerTopLevel(), wearRecord.getInnerBottomLevel());
        outfitClos.put(wearRecordId, outfit);
        return outfit;
    }

    // 이 시각 이전 피드백은 그 항목에 세지 않는다. 이미 반영한 근거를 다시 쓰지 않기 위해서다.
    // 21일 전, 마지막 직접 수정, 마지막 AI 변경 중 가장 늦은 시각이다.
    private LocalDateTime countSince(Long userId, String field, LocalDateTime now) {
        LocalDateTime days = now.minusDays(COUNT_WITHIN_DAYS);
        LocalDateTime edited = preferenceHistoryDao.selectLatestChange(userId, field);
        if (edited == null || edited.isBefore(days)) {
            return days;
        }
        return edited;
    }

    private void logDecisions(Long userId, SummaryState state) {
        StringBuilder detail = new StringBuilder();
        List<SummaryItem> items = state.getItems() == null ? List.of() : state.getItems();
        for (SummaryItem item : items) {
            String optionId = "keep";
            int delta = 0;
            SummaryChoice picked = choiceOf(state, item.getItemId());
            if (picked != null) {
                optionId = picked.getOptionId();
                delta = SummaryCandidates.afterOf(item, optionId) - item.getCurrent();
            }
            if (!detail.isEmpty()) {
                detail.append(' ');
            }
            detail.append(item.getField())
                    .append(" current=").append(item.getCurrent())
                    .append(" suggestion=").append(item.getCodeSuggestion())
                    .append(" choice=").append(optionId)
                    .append(" delta=").append(delta)
                    .append(" overlap=").append(item.getOverlapCount());
        }
        log.info("요약 결정 userId={} {}", userId, detail);
    }

    private static SummaryChoice choiceOf(SummaryState state, String itemId) {
        if (state.getChoices() == null) {
            return null;
        }
        for (SummaryChoice choice : state.getChoices()) {
            if (itemId.equals(choice.getItemId())) {
                return choice;
            }
        }
        return null;
    }
}
