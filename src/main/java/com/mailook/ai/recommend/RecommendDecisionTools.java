package com.mailook.ai.recommend;

import java.util.List;
import java.util.function.Function;

import org.springframework.ai.tool.annotation.Tool;

import com.mailook.recommend.service.RuleRecommender.LayeringPair;

// Bean으로 공유하지 않는다. 레이어링 요청마다 만들어 검증한 결과만 보관한다.
public final class RecommendDecisionTools {

    private final Function<List<LayeringPair>, List<String>> validate;
    private List<LayeringPair> selectedPairs;

    public RecommendDecisionTools(Function<List<LayeringPair>, List<String>> validate) {
        this.validate = validate;
    }

    @Tool(description = "선택한 레이어링 후보를 검증한다. 거절되면 구체적인 오류를 반영해 다시 선택한다.")
    public ValidationResult selectLayeringPairs(List<LayeringPair> pairs) {
        List<String> errors = validate.apply(pairs);
        if (!errors.isEmpty()) {
            return new ValidationResult(false, errors);
        }
        selectedPairs = List.copyOf(pairs);
        return new ValidationResult(true, List.of());
    }

    public boolean isAccepted() {
        return selectedPairs != null;
    }

    public List<LayeringPair> selectedPairs() {
        return selectedPairs == null ? List.of() : selectedPairs;
    }

    public record ValidationResult(boolean accepted, List<String> errors) {
    }
}
