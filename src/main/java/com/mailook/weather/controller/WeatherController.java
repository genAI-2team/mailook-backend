package com.mailook.weather.controller;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import com.mailook.global.exception.BusinessException;
import com.mailook.global.exception.ErrorCode;
import com.mailook.global.security.LoginUser;
import com.mailook.place.entity.Pupdate;
import com.mailook.place.service.RouteService;
import com.mailook.preference.entity.Preference;
import com.mailook.preference.service.PreferenceService;
import com.mailook.warmth.service.WarmthCalculator;
import com.mailook.weather.dto.MomentWeatherResponse;
import com.mailook.weather.dto.OutdoorMoment;
import com.mailook.weather.dto.WeatherSummaryResponse;
import com.mailook.weather.entity.WeatherSnapshot;
import com.mailook.weather.enums.WeatherKind;
import com.mailook.weather.service.OutdoorMomentService;
import com.mailook.weather.service.WeatherService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

// 로그인 사용자의 바깥 시점 예보. 홈에서 그날 동선 날씨를 볼 때 쓴다.
@RestController
@RequestMapping("/api/weather")
public class WeatherController {

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final DateTimeFormatter HOUR_MINUTE = DateTimeFormatter.ofPattern("HH:mm");

    private final WeatherService weatherService;
    private final RouteService routeService;
    private final OutdoorMomentService outdoorMomentService;
    private final PreferenceService preferenceService;
    private final WarmthCalculator warmthCalculator;

    public WeatherController(WeatherService weatherService, RouteService routeService,
            OutdoorMomentService outdoorMomentService, PreferenceService preferenceService,
            WarmthCalculator warmthCalculator) {
        this.weatherService = weatherService;
        this.routeService = routeService;
        this.outdoorMomentService = outdoorMomentService;
        this.preferenceService = preferenceService;
        this.warmthCalculator = warmthCalculator;
    }

    // 그날 바깥 시점의 예보. 화면 표시용이고, 피드백이 저장하는 기준 시점과는 따로 고른다.
    @GetMapping("/today")
    public List<MomentWeatherResponse> today(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        long userId = LoginUser.userId(jwt);
        LocalDateTime now = LocalDateTime.now(SEOUL);
        if (date == null) {
            date = now.toLocalDate();
        }
        List<Pupdate> route = routeService.getRoute(userId, date, null);
        List<OutdoorMoment> moments = outdoorMomentService.build(userId, date, route);
        if (moments == null || moments.isEmpty()) {
            return List.of();
        }
        double cold = 0;
        double heat = 0;
        try {
            Preference preference = preferenceService.getPreference(userId);
            cold = preference.getColdOffset();
            heat = preference.getHeatOffset();
        } catch (BusinessException exception) {
            if (exception.getErrorCode() != ErrorCode.RESOURCE_NOT_FOUND) {
                throw exception;
            }
        }
        int decidingSeq = warmthCalculator.decidingMoment(moments, cold, heat).getSeq();
        List<MomentWeatherResponse> responses = new ArrayList<>();
        for (OutdoorMoment moment : moments) {
            WeatherSnapshot snapshot = weatherService.getSnapshot(
                    moment.getNx(), moment.getNy(), moment.getForecastAt(), WeatherKind.FORECAST, now);
            MomentWeatherResponse item = new MomentWeatherResponse();
            item.setSeq(moment.getSeq());
            item.setMoment(moment.getMoment() == null ? null : moment.getMoment().name());
            item.setTime(moment.getForecastAt() == null ? null : moment.getForecastAt().format(HOUR_MINUTE));
            item.setPlaceId(moment.getPlaceId());
            String placeName = null;
            if (route != null && moment.getPlaceId() != null) {
                for (Pupdate place : route) {
                    if (moment.getPlaceId().equals(place.getPlaceId())) {
                        placeName = place.getName();
                        break;
                    }
                }
            }
            item.setPlaceName(placeName);
            item.setFeelsLike(snapshot.getFeelsLike());
            item.setTemperature(snapshot.getTemperature());
            item.setWindSpeed(snapshot.getWindSpeed());
            item.setHumidity(snapshot.getHumidity());
            item.setSky(snapshot.getSky());
            item.setPrecipitationType(snapshot.getPrecipitationType());
            item.setDeciding(moment.getSeq() == decidingSeq);
            responses.add(item);
        }
        return responses;
    }

    // [2026-12-08] 홈 날씨 띠: 집 출발 날씨와, 활동 장소에서 오늘 가장 추운 때(추운 날) 또는 가장 더운 때(더운 날).
    // placeIds를 주면 '오늘 동선 바꾸기'로 고른 활동 장소 기준이다(GET /api/places/route/today와 같은 규칙).
    @GetMapping("/today/summary")
    public WeatherSummaryResponse summary(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(name = "placeIds", required = false) List<Long> placeIds) {
        long userId = LoginUser.userId(jwt);
        if (date == null) {
            date = LocalDate.now(SEOUL);
        }
        List<Pupdate> route = routeService.getRoute(userId, date, placeIds);
        OutdoorMomentService.Summary summary = outdoorMomentService.summarize(date, route);
        WeatherSummaryResponse response = new WeatherSummaryResponse();
        if (summary.home != null || summary.peak != null) {
            response.setSeason(summary.cold ? "COLD" : "HOT");
        }
        response.setHome(toPoint(summary.home));
        response.setPeak(toPoint(summary.peak));
        response.setConditions(summary.conditions.stream().map(Enum::name).toList());
        return response;
    }

    private MomentWeatherResponse toPoint(OutdoorMomentService.Point point) {
        if (point == null) {
            return null;
        }
        WeatherSnapshot snapshot = point.snapshot;
        MomentWeatherResponse item = new MomentWeatherResponse();
        item.setMoment(point.kind);
        item.setTime(point.at.format(HOUR_MINUTE));
        item.setPlaceId(point.place.getPlaceId());
        item.setPlaceName(point.place.getName());
        item.setFeelsLike(snapshot.getFeelsLike());
        item.setTemperature(snapshot.getTemperature());
        item.setWindSpeed(snapshot.getWindSpeed());
        item.setHumidity(snapshot.getHumidity());
        item.setSky(snapshot.getSky());
        item.setPrecipitationType(snapshot.getPrecipitationType());
        return item;
    }
}
