package com.mailook.global.config;

import java.util.concurrent.Executor;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

// 피드백 저장 뒤 후속 작업(체질 요약, 다음 날 추천 미리 만들기)을 비동기로 처리하는 풀입니다. 호출은 @Async("feedbackTaskExecutor").
// [2026-12-11] 성향 정리만 하던 preferenceTaskExecutor에서 이름을 바꿨습니다. 동시 실행 수를 묶어 LLM 호출이 한꺼번에 몰리지 않게 합니다.
@Configuration
@EnableAsync
public class AsyncConfig {

	@Bean(name = "feedbackTaskExecutor")
	public Executor feedbackTaskExecutor() {
		ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
		executor.setCorePoolSize(2);
		executor.setMaxPoolSize(4);
		executor.setQueueCapacity(50);
		executor.setThreadNamePrefix("feedback-async-");
		executor.initialize();
		return executor;
	}

}
