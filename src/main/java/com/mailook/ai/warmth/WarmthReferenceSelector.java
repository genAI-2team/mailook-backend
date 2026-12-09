package com.mailook.ai.warmth;

import java.util.List;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

import com.mailook.closet.dto.ClothesClassification;
import com.mailook.warmth.dto.WarmthReference;

import lombok.extern.slf4j.Slf4j;

// 보온 근거 RAG의 2차 판단.
// 1차 분류 결과와 검색된 근거 문서를 주고, 가장 맞는 근거 하나를 고르게 한다.
// LLM은 id만 고르고, clo 숫자는 코드가 그 문서에서 꺼낸다.
@Slf4j
@Component
public class WarmthReferenceSelector {

    private static final String NONE = "NONE";

    private static final String INSTRUCTIONS = """
            너는 옷의 보온력(clo) 근거를 고르는 역할이다.
            사용자가 사진에서 분류한 옷 정보와, 검색으로 찾은 근거 문서 목록을 준다.
            목록에서 이 옷과 가장 비슷한 근거 하나를 골라 그 referenceId를 그대로 반환한다.

            고르는 기준
            1. 근거의 '종류'가 분류한 옷의 종류와 같은 것 중에서 고른다. 같은 종류가 없을 때만 다른 종류를 본다.
            2. 같은 종류 안에 소매 길이와 기장이 같은 priority 1(표준 표) 근거가 있으면 그중에서만 고른다.
               목 모양(라운드넥, 터틀넥)이나 이름이 priority 2 근거와 더 비슷해도 priority 1을 고른다.
               priority 2(국내 실측)는 측정 방식이 달라 표준 표보다 값이 낮게 나오는 경우가 많으므로,
               소매 길이와 기장이 같은 priority 1 근거가 없을 때만 고른다.
               단, priority 1 근거의 설명이 '얇은'인데 분류한 옷이 '두꺼운'·'기모'·'불투명'처럼 두께가 분명히 반대면
               그 priority 1 근거는 맞지 않는 것으로 본다.
               예: 두꺼운 타이즈는 얇은 스타킹(priority 1)이 아니라 불투명 타이즈(priority 2)를 고른다.
               예: 긴팔 니트는 긴팔 라운드넥 스웨터(priority 2)가 아니라 니트 스웨터(priority 1)를 고른다.
            3. 고를 수 있는 근거 중 기장(짧음/엉덩이/무릎/종아리)과 형태(소매 길이, 앞트임, 후드)가 같은 것을 고른다.
               예: 무릎까지 오는 롱패딩은 롱패딩·파카 근거, 엉덩이 위 숏패딩은 숏패딩·다운 재킷 근거다.
               근거 설명에 기장이 적혀 있지 않으면 모든 기장에 해당하는 근거로 본다.
               예: 미니스커트도 기장이 적혀 있지 않은 얇은 치마(priority 1)를 고른다.
            4. 두께와 소재(얇음/보통/두꺼움, 울, 다운, 데님 등)가 가까운 것을 본다.
               분류한 옷의 이름에 '얇은', '두꺼운', '도톰한', '청키' 같은 두께 표현이 없으면
               얇음·두꺼움 근거가 아니라 보통 두께 근거를 고른다.
            5. 범주 평균(priority 3)은 같은 종류의 개별 근거가 없을 때만 고른다.
            6. 팀 추정(priority 4)은 표준 표와 국내 실측에 없는 옷을 위해 팀이 정한 값이다.
               분류한 옷이 priority 1·2 근거 설명과는 다르고 팀 추정 근거 설명과 맞으면, 2번보다 먼저 그것을 고른다.
               예: 기모 타이즈는 기모 타이즈, 털·패딩 부츠는 털·패딩 부츠, 야구모자는 캡, 실크 스카프는 얇은 스카프를 고른다.
            7. 양말·신발·액세서리는 계절 용도(방한용·여름용·일반)를 함께 준다. 방한용이면 같은 종류 중 방한용 근거(더 따뜻한 쪽),
               여름용이나 일반이면 일반 근거(덜 따뜻한 쪽)를 고른다. 이 규칙은 2번(priority 1 우선)보다 먼저 적용한다.
               예: 방한용 스타킹·타이즈는 기모 타이즈, 방한용이 아닌 스타킹은 얇은 스타킹을 고른다.

            종류 자체가 다른 근거뿐이면 referenceId에 NONE을 반환한다.
            숫자를 새로 만들지 않는다. 목록에 없는 id를 쓰지 않는다.
            reason에는 고른 이유를 한 문장으로 쓴다.
            """;

    private final ChatClient chatClient;

    // 옷 분류와 같은 모델 설정을 쓴다. 사진 없이 글만 보낸다.
    public WarmthReferenceSelector(@Qualifier("classifyChatClient") ChatClient chatClient) {
        this.chatClient = chatClient;
    }

    // 근거 하나를 고른다. 맞는 근거가 없으면 null이다.
    public WarmthReference select(ClothesClassification clothes, List<WarmthReference> candidates) {
        ReferenceChoice choice = chatClient.prompt()
                .system(INSTRUCTIONS)
                .user(userText(clothes, candidates))
                .call()
                .entity(ReferenceChoice.class);

        if (choice == null || choice.getReferenceId() == null || NONE.equalsIgnoreCase(choice.getReferenceId().strip())) {
            log.info("보온 근거 선택: 없음 reason={}", choice == null ? null : choice.getReason());
            return null;
        }
        String id = choice.getReferenceId().strip();
        // 넘겨준 후보 안에서만 고를 수 있다.
        WarmthReference picked = candidates.stream()
                .filter(candidate -> candidate.getReferenceId().equals(id))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("후보에 없는 근거 id: " + id));
        log.info("보온 근거 선택 referenceId={} reason={}", picked.getReferenceId(), choice.getReason());
        return picked;
    }

    private static String userText(ClothesClassification clothes, List<WarmthReference> candidates) {
        StringBuilder text = new StringBuilder();
        text.append("[분류한 옷]\n")
                .append("이름: ").append(clothes.getName()).append('\n')
                .append("분류: ").append(clothes.getCategory()).append('\n')
                .append("종류: ").append(clothes.getSubType()).append('\n')
                .append("소재: ").append(clothes.getMaterial()).append('\n')
                .append("목을 덮음: ").append(clothes.isNeckCover()).append('\n')
                .append("계절 용도: ").append(seasonLabel(clothes)).append("\n\n")
                .append("[근거 후보]\n");
        for (WarmthReference candidate : candidates) {
            text.append("- referenceId: ").append(candidate.getReferenceId())
                    .append(" | ").append(candidate.getDescription())
                    .append(" | clo ").append(candidate.getClo())
                    .append(" | 출처 ").append(candidate.getSource())
                    .append(" | priority ").append(candidate.getPriority())
                    .append('\n');
        }
        return text.toString();
    }

    private static String seasonLabel(ClothesClassification clothes) {
        if (clothes.getSeasonUse() == null) {
            return "해당 없음";
        }
        return switch (clothes.getSeasonUse()) {
            case WINTER -> "방한용";
            case SUMMER -> "여름용";
            case NORMAL -> "일반";
        };
    }
}
