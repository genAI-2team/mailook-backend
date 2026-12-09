package com.mailook.ai.config;

import java.time.Duration;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.mailook.ai.recommend.RecommendDecisionChat;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@Configuration
public class AiConfig {

    private static final String RECOMMEND_MODEL = "gpt-6.1-terra";
    private static final String RECOMMEND_REASONING_EFFORT = "low";

    // 성향, 새벽 배치. 이 모델은 temperature 1만 받는다.
    // 도구(chooseOption 등)를 쓰므로 reasoning effort는 none이어야 한다.
    // chat completions에서 도구와 reasoning effort를 같이 보내면 400(Function tools with reasoning_effort are not supported)이 난다.
    @Bean
    public ChatClient preferenceChatClient(ChatClient.Builder builder) {
        return builder
                .defaultOptions(
                        OpenAiChatOptions.builder()
                                .model("gpt-6-sol")
                                .temperature(1.0)
                                .reasoningEffort("none")
                                .build()
                )
                .build();
    }

    // 옷 분류. reasoning effort가 none이 아니어도, 기본값 0.7이 나가지 않게 temperature는 1만 둔다.
    @Bean
    public ChatClient classifyChatClient(ChatClient.Builder builder) {
        return builder
                .defaultOptions(
                        OpenAiChatOptions.builder()
                                .model("gpt-6.1-terra")
                                .temperature(1.0)
                                .reasoningEffort("low")
                                .build()
                )
                .build();
    }

    // 추천. 옷 분류와 같은 옵션.
    @Bean
    public ChatClient recommendChatClient(ChatClient.Builder builder) {
        return builder
                .defaultOptions(
                        OpenAiChatOptions.builder()
                                .model(RECOMMEND_MODEL)
                                .temperature(1.0)
                                .reasoningEffort(RECOMMEND_REASONING_EFFORT)
                                .build()
                )
                .build();
    }

    // 온도·레이어링 판단은 현재 모델의 도구 호출을 지원하는 Responses API로 보낸다.
    @Bean
    public RecommendDecisionChat recommendDecisionChat(RestClient.Builder builder, ObjectMapper objectMapper,
            @Value("${spring.ai.openai.chat.api-key:${spring.ai.openai.api-key}}") String apiKey,
            @Value("${spring.ai.openai.chat.base-url:${spring.ai.openai.base-url:https://api.openai.com}}") String baseUrl) {
        var httpClient = java.net.http.HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
        var requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(Duration.ofSeconds(60));
        RestClient client = builder.clone().baseUrl(baseUrl).requestFactory(requestFactory)
                .defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + apiKey).build();
        return new RecommendDecisionChat(client, objectMapper, RECOMMEND_MODEL, RECOMMEND_REASONING_EFFORT);
    }

}
