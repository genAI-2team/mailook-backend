package com.mailook.wear.dao;

import java.time.LocalDate;
import java.util.List;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import com.mailook.closet.entity.Clothes;
import com.mailook.wear.dto.WearRecordResponse;
import com.mailook.wear.entity.WearRecord;

@Mapper
public interface WearRecordDao {
    // 기간 안의 착용 기록과 옷, 피드백, 체감온도를 한 번에 조회한다. 기록 단위로 페이지를 자른다.
    List<WearRecordResponse> findHistory(
            @Param("userId") long userId,
            @Param("from") LocalDate from,
            @Param("to") LocalDate to,
            @Param("limit") int limit,
            @Param("offset") int offset);

    // 본인의 착용 기록 한 건을 조회한다. 착용 날짜와 추천 ID를 포함한다.
    // 없거나 다른 사용자의 기록이면 null을 반환하며, 최근 3개월 제한은 적용하지 않는다.
    WearRecord findOwned(
            @Param("userId") long userId,
            @Param("wearRecordId") long wearRecordId);

    // 실제 착용한 옷 중 clo 값이 있는 옷의 보온력 목록을 조회한다.
    // 해당하는 옷이 없으면 빈 목록을 반환한다. 호출 전에 본인 기록인지 확인해야 한다.
    List<Double> findClos(@Param("wearRecordId") long wearRecordId);

    // 이 기록에 연결된 옷 ID. 호출 전에 본인 기록인지 확인해야 한다.
    List<Long> findClothesIds(@Param("wearRecordId") long wearRecordId);

    // 그날 본인 기록. 없으면 null. forUpdate면 덮어쓰기 동안 같은 날 기록을 잠근다.
    WearRecord findByDate(
            @Param("userId") long userId,
            @Param("wornDate") LocalDate wornDate,
            @Param("forUpdate") boolean forUpdate);

    // 이 기록에 피드백이 있으면 true. 피드백이 있으면 기록은 잠긴다.
    boolean hasFeedback(@Param("wearRecordId") long wearRecordId);

    // 새 기록을 만들고 wearRecordId를 채운다. 같은 날 기록이 있으면 UNIQUE 위반이 난다.
    int insert(WearRecord wearRecord);

    // 피드백 전 기록을 새 값으로 덮어쓴다.
    int update(WearRecord wearRecord);

    // 기록의 옷을 모두 뗀다. 덮어쓸 때 새 옷을 넣기 전에 부른다.
    int deleteItems(@Param("wearRecordId") long wearRecordId);

    // 기록에 입은 옷을 붙인다.
    int insertItems(
            @Param("wearRecordId") long wearRecordId,
            @Param("clothesIds") List<Long> clothesIds);

    // 기록에 붙은 옷. 지운 옷도 지난 기록 표시를 위해 그대로 돌려준다.
    List<Clothes> findClothes(@Param("wearRecordId") long wearRecordId);

}
