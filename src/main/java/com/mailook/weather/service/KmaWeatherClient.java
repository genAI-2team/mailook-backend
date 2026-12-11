package com.mailook.weather.service;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mailook.weather.dto.WeatherReading;
import com.mailook.weather.enums.WeatherKind;

import lombok.extern.slf4j.Slf4j;

// 기상청 단기예보 조회서비스(공공데이터포털). weather.client=kma 일 때만 만든다.
// 예보(FORECAST)는 단기예보(getVilageFcst)의 TMP·WSD·REH·PTY·SKY, 관측(OBSERVED)은 초단기실황(getUltraSrtNcst)의 T1H·WSD·REH·PTY다.
// 인증키는 환경 변수 KMA_SERVICE_KEY(또는 kma.service-key)로만 받고, 코드·로그에 남기지 않는다.
@Slf4j
@Component
@ConditionalOnProperty(name = "weather.client", havingValue = "kma")
public class KmaWeatherClient implements WeatherClient {

    private static final String BASE_URL = "https://apis.data.go.kr/1360000/VilageFcstInfoService_2.0";
    private static final int ROWS = 1000;
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyyMMdd");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HHmm");
    // 기상청은 결측을 +900 이상 / -900 이하로 준다.
    private static final double MISSING = 900;

    private final RestClient client;
    private final ObjectMapper objectMapper;
    private final String serviceKey;

    public KmaWeatherClient(ObjectMapper objectMapper,
            @Value("${kma.service-key:${KMA_SERVICE_KEY:}}") String serviceKey) {
        if (serviceKey == null || serviceKey.isBlank()) {
            throw new IllegalStateException("weather.client=kma 인데 기상청 인증키(KMA_SERVICE_KEY)가 없습니다.");
        }
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(3000);
        factory.setReadTimeout(5000);
        this.client = RestClient.builder().requestFactory(factory).build();
        this.objectMapper = objectMapper;
        // 공공데이터포털은 인코딩 키와 디코딩 키를 함께 준다. 이미 인코딩된 키(%가 있음)는 그대로 쓰고, 디코딩 키는 한 번 인코딩한다.
        String key = serviceKey.strip();
        this.serviceKey = key.contains("%") ? key : URLEncoder.encode(key, StandardCharsets.UTF_8);
    }

    @Override
    public List<WeatherReading> readAll(int nx, int ny, LocalDateTime baseAt, WeatherKind kind) {
        if (kind == WeatherKind.OBSERVED) {
            return observed(nx, ny, baseAt);
        }
        return forecast(nx, ny, baseAt);
    }

    // 이번 발표는 발표 다음 시각부터 들어 있다. 그날 이른 시각과 전날 시각은 앞선 발표(전날 02시·그날 02시)로 채우고,
    // 같은 시각은 늦은 발표가 덮어쓴다. 앞선 발표를 못 받아도(조회 기간 밖 등) 이번 발표만으로 돌려준다.
    private List<WeatherReading> forecast(int nx, int ny, LocalDateTime baseAt) {
        Map<LocalDateTime, WeatherReading> byTime = new TreeMap<>();
        List<LocalDateTime> earlier = List.of(baseAt.toLocalDate().minusDays(1).atTime(2, 0),
                baseAt.toLocalDate().atTime(2, 0));
        for (LocalDateTime base : earlier) {
            if (!base.isBefore(baseAt)) {
                continue;
            }
            try {
                parseForecast(items("getVilageFcst", nx, ny, base)).forEach(reading -> byTime.put(reading.getForecastAt(), reading));
            } catch (RuntimeException exception) {
                log.info("기상청 앞선 발표를 받지 못해 건너뜀 nx={} ny={} base={} error={}",
                        nx, ny, base, exception.getMessage());
            }
        }
        parseForecast(items("getVilageFcst", nx, ny, baseAt)).forEach(reading -> byTime.put(reading.getForecastAt(), reading));
        return new ArrayList<>(byTime.values());
    }

    // 초단기실황은 그 시각 한 줄뿐이다. 하늘 상태(SKY)는 실황에 없어 비운다.
    private List<WeatherReading> observed(int nx, int ny, LocalDateTime baseAt) {
        WeatherReading reading = parseObserved(items("getUltraSrtNcst", nx, ny, baseAt), baseAt);
        return reading == null ? List.of() : List.of(reading);
    }

    // 단기예보 항목(category, fcstDate, fcstTime, fcstValue)을 시각별로 묶는다. 기온(TMP)이 없는 시각은 뺀다.
    static List<WeatherReading> parseForecast(List<JsonNode> items) {
        Map<LocalDateTime, Map<String, String>> values = new TreeMap<>();
        for (JsonNode item : items) {
            LocalDateTime at = LocalDateTime.of(LocalDate.parse(item.path("fcstDate").asText(), DATE),
                    LocalTime.parse(item.path("fcstTime").asText(), TIME));
            values.computeIfAbsent(at, key -> new HashMap<>())
                    .put(item.path("category").asText(), item.path("fcstValue").asText());
        }
        List<WeatherReading> readings = new ArrayList<>();
        values.forEach((at, value) -> {
            WeatherReading reading = reading(value, "TMP", at);
            if (reading != null) {
                readings.add(reading);
            }
        });
        return readings;
    }

    // 초단기실황 항목(category, obsrValue). 기온(T1H)이 없으면 null이다.
    static WeatherReading parseObserved(List<JsonNode> items, LocalDateTime at) {
        Map<String, String> value = new HashMap<>();
        for (JsonNode item : items) {
            value.put(item.path("category").asText(), item.path("obsrValue").asText());
        }
        return reading(value, "T1H", at);
    }

    // 풍속·습도가 비었거나 결측이면 0으로 둔다. 강수 형태가 없으면 없음(0)이다.
    private static WeatherReading reading(Map<String, String> value, String temperatureKey, LocalDateTime at) {
        Double temperature = number(value.get(temperatureKey));
        if (temperature == null) {
            return null;
        }
        Double wind = number(value.get("WSD"));
        Double humidity = number(value.get("REH"));
        return new WeatherReading(temperature, wind == null ? 0 : wind,
                humidity == null ? 0 : (int) Math.round(humidity),
                value.getOrDefault("PTY", "0"), value.get("SKY"), at);
    }

    private static Double number(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        try {
            double number = Double.parseDouble(text.strip());
            return Math.abs(number) >= MISSING ? null : number;
        } catch (NumberFormatException exception) {
            return null;
        }
    }

    // 한 발표의 항목 전부. 한 쪽에 ROWS개씩 읽고 totalCount까지 넘긴다.
    private List<JsonNode> items(String operation, int nx, int ny, LocalDateTime base) {
        List<JsonNode> items = new ArrayList<>();
        for (int page = 1; ; page++) {
            JsonNode body = call(operation, nx, ny, base, page);
            body.path("items").path("item").forEach(items::add);
            if (page * ROWS >= body.path("totalCount").asInt(0)) {
                return items;
            }
        }
    }

    // 인증키가 주소에 들어가므로 주소는 로그에 남기지 않는다.
    private JsonNode call(String operation, int nx, int ny, LocalDateTime base, int page) {
        URI uri = URI.create(BASE_URL + "/" + operation + "?serviceKey=" + serviceKey
                + "&pageNo=" + page + "&numOfRows=" + ROWS + "&dataType=JSON"
                + "&base_date=" + base.format(DATE) + "&base_time=" + base.format(TIME)
                + "&nx=" + nx + "&ny=" + ny);
        String text = client.get().uri(uri).retrieve().body(String.class);
        JsonNode root;
        try {
            root = objectMapper.readTree(text == null ? "" : text);
        } catch (JsonProcessingException exception) {
            // 인증키 오류 등은 JSON이 아니라 XML로 온다. 본문에는 키가 없으니 앞부분만 남긴다.
            throw new IllegalStateException("기상청 응답이 JSON이 아닙니다: " + head(text));
        }
        JsonNode header = root.path("response").path("header");
        String code = header.path("resultCode").asText();
        if (!"00".equals(code)) {
            // [2026-12-11] 어느 격자·발표에서 났는지 알 수 있게 요청 값을 같이 남긴다(인증키는 넣지 않음).
            throw new IllegalStateException("기상청 오류 resultCode=%s resultMsg=%s operation=%s nx=%d ny=%d base=%s %s".formatted(
                    code, header.path("resultMsg").asText(), operation, nx, ny, base, head(text)));
        }
        return root.path("response").path("body");
    }

    private static String head(String text) {
        if (text == null) {
            return "(본문 없음)";
        }
        String compact = text.replaceAll("\\s+", " ");
        return compact.length() > 200 ? compact.substring(0, 200) : compact;
    }
}
