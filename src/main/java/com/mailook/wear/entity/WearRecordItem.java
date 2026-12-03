package com.mailook.wear.entity;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** wear_record_items 테이블에서 착용 기록과 실제로 입은 옷을 연결한다. */
@Getter
@Setter
@NoArgsConstructor
public class WearRecordItem {
    // 두 ID가 합쳐져 복합 기본 키를 구성한다.
    private Long wearRecordId;
    private Long clothesId;
}
