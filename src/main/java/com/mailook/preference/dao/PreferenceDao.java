package com.mailook.preference.dao;

import com.mailook.preference.entity.Preference;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface PreferenceDao {
    // 전반적으로 성향의 경우 수정되지만 삭제되지 않기 때문에(유저에 종속됨) 삭제 로직은 구현하지 않습니다.

    // 사용자 성향 요약
    Preference selectByUserId(Long userId);

    // 회원가입 당시 초기 성향을 생성. 가입시 생성된 userId를 이용
    int insert(Preference preference);

    // 추위·더위 보정과 feedbackCount를 수정
    int updateOffsets(Preference preference);

    // 사용자가 직접 고칠 때 값과 해당 값에 대한 잠금 처리(Locked)를 설정
    int updateByUser(Preference preference);

    // 피드백이 저장될 때 수를 1 늘린다. 성향 줄이 없으면 0을 돌려준다.
    int increaseFeedbackCount(Long userId);

    // 요약이 고른 값, 잠금, 요약 시각을 저장한다.
    int updateAfterSummary(Preference preference);

    // 최근 피드백이 summarized_at보다 늦고, 저장된 지 withinMinutes분 이내면 true.
    boolean isSummarizing(@Param("userId") Long userId, @Param("withinMinutes") int withinMinutes);
}
