package com.mailook.ai.recommend;

import com.mailook.ai.recommend.dto.LayeringValidationResult;
import java.util.List;
import java.util.function.Function;

import org.springframework.ai.tool.annotation.Tool;


import com.mailook.recommend.dto.LayeringPair;

// Bean으로 공유하지 않는다. 레이어링 요청마다 만들어 검증한 결과만 보관한다.
public final class RecommendDecisionTools {

    private final Function<List<LayeringPair>, List<String>> validate;
    private List<LayeringPair> selectedPairs;

    public RecommendDecisionTools(Function<List<LayeringPair>, List<String>> validate) {
        this.validate = validate;
    }

    @Tool(description = "선택한 레이어링 후보를 검증한다. 거절되면 구체적인 오류를 반영해 다시 선택한다.")
    public LayeringValidationResult selectLayeringPairs(List<LayeringPair> pairs) {
        List<String> errors = validate.apply(pairs);
        if (!errors.isEmpty()) {
            return new LayeringValidationResult(false, errors);
        }
        selectedPairs = List.copyOf(pairs);
        return new LayeringValidationResult(true, List.of());
    }

    public boolean isAccepted() {
        return selectedPairs != null;
    }

    public List<LayeringPair> selectedPairs() {
        return selectedPairs == null ? List.of() : selectedPairs;
    }

}
