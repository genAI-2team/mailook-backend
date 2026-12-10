package com.mailook.weather.service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import com.mailook.global.exception.BusinessException;
import com.mailook.global.exception.ErrorCode;
import com.mailook.weather.dao.WeatherSnapshotDao;
import com.mailook.weather.dto.WeatherReading;
import com.mailook.weather.entity.WeatherSnapshot;
import com.mailook.weather.enums.WeatherKind;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

// 격자·시각 날씨를 스냅샷으로 남긴다. 한 발표는 WeatherClient.readAll로 한 번에 가져온다.
// weather.client=mock 이면 시연 값, kma 이면 기상청이다. 같은 발표면 있는 줄을 쓰고, 값이 같으면 새 줄을 만들지 않는다.
// 호출이 실패하거나 요청 시각이 이번 발표에 없고, 직전 스냅샷이 있으면 그 발표를 쓴다.
@Slf4j
@Service
public class WeatherService {

    private static final int[] FORECAST_HOURS = {2, 5, 8, 11, 14, 17, 20, 23};

    private final WeatherSnapshotDao snapshotDao;
    private final WeatherClient weatherClient;
    private final FeelsLikeCalculator feelsLikeCalculator;

    public WeatherService(WeatherSnapshotDao snapshotDao,
            @Autowired(required = false) WeatherClient weatherClient,
            FeelsLikeCalculator feelsLikeCalculator) {
        this.snapshotDao = snapshotDao;
        this.weatherClient = weatherClient;
        this.feelsLikeCalculator = feelsLikeCalculator;
    }

    // 저장된 스냅샷 한 건. 없으면 null이다. 저장해 둔 추천의 기준 시점 날씨를 다시 볼 때 쓴다.
    public WeatherSnapshot findById(long weatherSnapshotId) {
        return snapshotDao.selectById(weatherSnapshotId);
    }

    // now 기준의 최신 발표로 그 격자·시각 날씨를 가져온다.
    // 발표가 다르면 그 격자·발표의 시간대를 한 번에 저장하고, 요청한 시각을 돌려준다.
    public WeatherSnapshot getSnapshot(int nx, int ny, LocalDateTime forecastAt, WeatherKind kind, LocalDateTime now) {
        LocalDateTime baseAt = baseAt(kind, now);
        WeatherSnapshot latest = snapshotDao.selectLatest(nx, ny, forecastAt, kind);
        if (latest != null && baseAt.equals(latest.getBaseAt())) {
            return latest;
        }
        // 예보는 발표일 전날 0시보다 이른 시각이 어떤 발표에도 없다(기상청 단기예보·모의 모두).
        // 저장해 둔 값이 있으면 그걸 쓰고, 없으면 기상청을 부르지 않고 422로 돌려준다.
        if (kind == WeatherKind.FORECAST && forecastAt.isBefore(baseAt.toLocalDate().minusDays(1).atStartOfDay())) {
            if (latest != null) {
                return latest;
            }
            throw new BusinessException(ErrorCode.WEATHER_UNAVAILABLE, null);
        }
        if (weatherClient == null) {
            throw new IllegalStateException("weather.client 값에 맞는 날씨 구현이 없습니다(kma 또는 mock).");
        }

        List<WeatherReading> readings;
        try {
            readings = weatherClient.readAll(nx, ny, baseAt, kind);
        } catch (RuntimeException error) {
            if (latest != null && latest.getKind() == kind) {
                log.warn("날씨 조회 실패, 직전 발표를 사용 nx={} ny={} forecastAt={} kind={} baseAt={} error={}",
                        nx, ny, forecastAt, kind, latest.getBaseAt(), error.getClass().getSimpleName(), error);
                return latest;
            }
            throw error;
        }

        WeatherSnapshot requested = null;
        WeatherReading sameHour = null;
        LocalDateTime hour = forecastAt.withMinute(0).withSecond(0).withNano(0);
        if (readings != null) {
            for (WeatherReading reading : readings) {
                if (reading == null || reading.getForecastAt() == null) {
                    continue;
                }
                WeatherSnapshot saved = store(nx, ny, kind, baseAt, reading);
                if (forecastAt.equals(reading.getForecastAt())) {
                    requested = saved;
                }
                LocalDateTime readingHour = reading.getForecastAt().withMinute(0).withSecond(0).withNano(0);
                if (hour.equals(readingHour) && forecastAt.toLocalDate().equals(reading.getForecastAt().toLocalDate())) {
                    sameHour = reading;
                }
            }
        }
        if (requested != null) {
            return requested;
        }
        // 정시가 아닌 시각은 같은 날짜·시의 값을 그 시각으로 한 번 더 저장한다. 호출은 늘리지 않는다.
        if (sameHour != null) {
            return store(nx, ny, kind, baseAt, new WeatherReading(
                    sameHour.getTemperature(), sameHour.getWindSpeed(), sameHour.getHumidity(),
                    sameHour.getPrecipitationType(), sameHour.getSky(), forecastAt));
        }
        if (latest != null) {
            log.warn("이 발표에 요청 시각이 없어 직전 발표를 사용 nx={} ny={} forecastAt={} kind={} baseAt={}",
                    nx, ny, forecastAt, kind, latest.getBaseAt());
            return latest;
        }
        throw new BusinessException(ErrorCode.WEATHER_UNAVAILABLE, "그 시각의 날씨가 이번 발표에 없어요.", null);
    }

    private WeatherSnapshot store(int nx, int ny, WeatherKind kind, LocalDateTime baseAt, WeatherReading reading) {
        LocalDateTime at = reading.getForecastAt();
        WeatherSnapshot existing = snapshotDao.selectLatest(nx, ny, at, kind);
        double temperature = reading.getTemperature();
        double windSpeed = reading.getWindSpeed();
        int humidity = reading.getHumidity();
        WeatherSnapshot created = new WeatherSnapshot();
        created.setNx(nx);
        created.setNy(ny);
        created.setForecastAt(at);
        created.setKind(kind);
        created.setBaseAt(baseAt);
        created.setTemperature(temperature);
        created.setFeelsLike(feelsLikeCalculator.calc(temperature, windSpeed, humidity));
        created.setWindSpeed(windSpeed);
        created.setHumidity(humidity);
        created.setPrecipitationType(reading.getPrecipitationType());
        created.setSky(reading.getSky());
        // 이번 발표 줄이 이미 있으면 값이 달라도 다시 넣지 않는다. 발표 시각이 같은데 시나리오만 바뀌면 유니크에 걸린다.
        if (existing != null && baseAt.equals(existing.getBaseAt())) {
            return existing;
        }
        if (existing != null && sameWeather(existing, created)) {
            return existing;
        }
        snapshotDao.insert(created);
        return created;
    }

    // 예보 발표는 02·05·08·11·14·17·20·23시, 10분 뒤부터 쓸 수 있다.
    // 관측은 매시 정각 값이고, 40분부터 쓸 수 있다.
    static LocalDateTime baseAt(WeatherKind kind, LocalDateTime now) {
        LocalDateTime trimmed = now.withSecond(0).withNano(0);
        if (kind == WeatherKind.OBSERVED) {
            LocalDateTime hour = trimmed.withMinute(0);
            if (trimmed.getMinute() < 40) {
                return hour.minusHours(1);
            }
            return hour;
        }

        LocalDateTime available = trimmed.minusMinutes(10);
        int minuteOfDay = available.getHour() * 60 + available.getMinute();
        int chosen = -1;
        for (int hour : FORECAST_HOURS) {
            if (hour * 60 <= minuteOfDay) {
                chosen = hour;
            }
        }
        LocalDate date = available.toLocalDate();
        if (chosen < 0) {
            return date.minusDays(1).atTime(23, 0);
        }
        return date.atTime(chosen, 0);
    }

    private boolean sameWeather(WeatherSnapshot saved, WeatherSnapshot next) {
        if (saved.getTemperature() != next.getTemperature()) return false;
        if (saved.getFeelsLike() != next.getFeelsLike()) return false;
        if (saved.getWindSpeed() != next.getWindSpeed()) return false;
        if (saved.getHumidity() != next.getHumidity()) return false;
        if (!Objects.equals(saved.getPrecipitationType(), next.getPrecipitationType())) return false;
        return Objects.equals(saved.getSky(), next.getSky());
    }
}
