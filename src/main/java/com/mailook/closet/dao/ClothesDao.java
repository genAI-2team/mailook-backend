package com.mailook.closet.dao;

import java.util.List;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import com.mailook.closet.entity.Clothes;
import com.mailook.closet.enums.ClothesCategory;
import com.mailook.closet.enums.OccasionTag;
import com.mailook.closet.enums.StorageStatus;

/** 옷과 옷 묶음에 연결된 상황 태그를 조회하고 변경하는 MyBatis 인터페이스다. */
@Mapper
public interface ClothesDao {
    // 옷 한 벌을 등록하고 생성한 ID를 전달받은 엔티티에 설정한다.
    int insert(Clothes clothes);

    // 묶음이 공유하는 옷 정보를 같은 묶음 전체에 반영한다. 보관 위치와 상태는 고른 그 벌만 바꾼다.
    int update(@Param("changes") Clothes changes);

    // 카테고리와 보관 상태 조건에 맞는 활성 옷을 묶음당 한 벌씩, 요청한 페이지만큼 조회한다.
    public List<Clothes> findAllByUserId(
            @Param("userId") long userId,
            @Param("category") ClothesCategory category,
            @Param("storageStatus") StorageStatus storageStatus,
            @Param("limit") int limit,
            @Param("offset") int offset);

    // 같은 조건의 옷 묶음 수. 페이지 계산에 쓴다.
    long countByUserId(
            @Param("userId") long userId,
            @Param("category") ClothesCategory category,
            @Param("storageStatus") StorageStatus storageStatus);

    // 사용자 소유의 활성 옷 한 벌을 조회한다. 해당 옷이 없으면 null을 반환한다.
    Clothes findByUserIdAndClothesId(@Param("userId") long userId, @Param("clothesId") long clothesId);

    // 태그를 저장하는 묶음 대표 옷 ID를 반환한다. 없으면 null이다.
    Long findGroupRoot(@Param("userId") long userId, @Param("clothesId") long clothesId);

    // 묶음 대표 ID에 연결된 상황 태그 목록을 조회한다.
    List<OccasionTag> findTags(@Param("clothesId") long clothesId);

    // 태그를 교체할 때 묶음 대표 ID에 연결된 기존 태그를 모두 제거한다.
    int deleteTags(@Param("clothesId") long clothesId);

    // 묶음 대표 ID에 새 상황 태그 목록을 등록한다.
    int insertTags(@Param("clothesId") long clothesId, @Param("tags") List<OccasionTag> tags);

    // 보관 위치를 수정한다. 없으면 지정 없음이다. 상태가 있으면 상태도 수정한다.
    int updateStorage(@Param("changes") Clothes changes);

    // 같은 묶음에서 사진 경로가 일치하고 직접 수정하지 않은 옷에 AI 분류 결과를 반영한다.
    int updateClassification(Clothes clothes);

    // 같은 묶음의 사진 경로를 함께 바꾼다.
    int updatePhoto(@Param("userId") long userId, @Param("clothesId") long clothesId,
            @Param("imageUrl") String imageUrl);

    // 선택한 옷과 같은 묶음의 활성 옷에 삭제 시각을 기록한다.
    int delete(@Param("userId") long userId, @Param("clothesId") long clothesId);
}
