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
            2. 그중 기장(짧음/엉덩이/무릎/종아리)과 형태(소매 길이, 앞트임, 후드)가 같은 것을 고른다.
               예: 무릎까지 오는 롱패딩은 롱패딩·파카 근거, 엉덩이 위 숏패딩은 숏패딩·다운 재킷 근거다.
            3. 두께와 소재(얇음/보통/두꺼움, 울, 다운, 데님 등)가 가까운 것을 본다.
            4. 그래도 비슷한 후보가 여럿이면 priority 숫자가 작은 것(1 표준 표, 2 국내 실측, 3 범주 평균, 4 팀 기준)을 고른다.
            5. 범주 평균(priority 3)은 같은 종류의 개별 근거가 없을 때만 고른다.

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
                .append("목을 덮음: ").append(clothes.isNeckCover()).append("\n\n")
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
}
