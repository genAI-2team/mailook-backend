package com.mailook.feedback.dto;

import java.util.List;
import com.mailook.closet.enums.OccasionTag;
import com.mailook.feedback.enums.BodyPart;
import com.mailook.feedback.enums.DayContext;
import com.mailook.feedback.enums.PreferenceChoice;
import com.mailook.feedback.enums.Sensation;
import com.mailook.feedback.enums.WeatherFactor;
import lombok.Data;
import lombok.NoArgsConstructor;

// 피드백 저장. preference만 필수다. 나머지 선택 목록이 비어 있으면 그 테이블은 쓰지 않는다.
@Data
@NoArgsConstructor
public class FeedbackCreateRequest {
    private Long wearRecordId;
    private PreferenceChoice preference;
    private Sensation sensation;
    private List<BodyPart> bodyParts;
    private List<WeatherFactor> weatherFactors;
    private List<DayContext> dayContexts;
    private String memo;
    // 입은 옷의 상황 태그. 없거나 어떤 옷의 tags가 null이면 그 옷의 태그는 그대로 둔다.
    private List<ClothesTagChange> clothesTags;

    @Data
    @NoArgsConstructor
    public static class ClothesTagChange {
        private Long clothesId;
        private List<OccasionTag> tags;
    }
}
