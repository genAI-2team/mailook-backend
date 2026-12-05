package com.mailook.ai.preference;

import com.mailook.preference.dto.SummaryState;

// LLM 호출. 예외가 나면 요약 서비스는 저장하지 않는다.
public interface PreferenceSummaryCaller {

    // 도구 호출이 끝난 뒤 남은 글(반환 글). 성향 문장으로 저장하지 않는다.
    String complete(SummaryState state);
}
