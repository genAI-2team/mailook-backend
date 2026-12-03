package com.mailook.closet.dao;

import java.util.List;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import com.mailook.closet.dto.ClothesClassification;
import com.mailook.closet.dto.ClothesPieceCreateRequest;
import com.mailook.closet.dto.ClothesUpdateRequest;
import com.mailook.closet.entity.Clothes;
import com.mailook.closet.enums.ClothesCategory;
import com.mailook.closet.enums.OccasionTag;
import com.mailook.closet.enums.StorageStatus;

/** 옷과 옷 묶음에 연결된 상황 태그를 조회하고 변경하는 MyBatis 인터페이스다. */
@Mapper
public interface ClothesDao {
    // 옷 한 벌을 등록하고 생성한 ID를 전달받은 엔티티에 설정한다.
    int insert(Clothes clothes);

    // 전달받은 보관 위치마다 한 벌씩 같은 묶음으로 등록한다.
    public int insertBatch(@Param("clothes") Clothes clothes, @Param("pieces") List<ClothesPieceCreateRequest> pieces);
    // 사용자 소유의 활성 옷 정보를 수정한다. 기본 정보가 달라지면 직접 수정 상태로 표시한다.
    int update(@Param("userId") long userId, @Param("clothesId") long clothesId,
            @Param("changes") ClothesUpdateRequest changes);

    // 카테고리와 보관 상태 조건에 맞는 활성 옷을 묶음당 한 벌씩 조회한다.
    public List<Clothes> findAllByUserId(
            @Param("userId") long userId,
            @Param("category") ClothesCategory category,
            @Param("storageStatus") StorageStatus storageStatus);

    // 사용자 소유의 활성 옷 한 벌을 조회한다. 해당 옷이 없으면 null을 반환한다.
    Clothes findByUserIdAndClothesId(@Param("userId") long userId, @Param("clothesId") long clothesId);

    // 같은 묶음에 대한 동시 변경을 막기 위해 대표 행을 잠그고 그 ID를 반환한다.
    Long lockGroupRoot(@Param("userId") long userId, @Param("clothesId") long clothesId);

    // 묶음 대표 ID에 연결된 상황 태그 목록을 조회한다.
    List<OccasionTag> findTags(@Param("clothesId") long clothesId);

    // 태그를 교체할 때 묶음 대표 ID에 연결된 기존 태그를 모두 제거한다.
    int deleteTags(@Param("clothesId") long clothesId);

    // 묶음 대표 ID에 새 상황 태그 목록을 등록한다.
    int insertTags(@Param("clothesId") long clothesId, @Param("tags") List<OccasionTag> tags);

    // 요청에 포함된 보관 위치와 상태만 수정한다. 위치가 명시된 경우 null로 해제할 수 있다.
    int updateStorage(
            @Param("userId") long userId,
            @Param("clothesId") long clothesId,
            @Param("locationSpecified") boolean locationSpecified,
            @Param("storageLocationId") Long storageLocationId,
            @Param("storageStatus") StorageStatus storageStatus);

    // 사진 경로가 일치하고 사용자가 직접 수정하지 않은 활성 옷에 AI 분류 결과를 반영한다.
    int updateClassification(
            @Param("userId") long userId,
            @Param("clothesId") long clothesId,
            @Param("imageUrl") String imageUrl,
            @Param("result") ClothesClassification result);

    // 사용자 소유의 활성 옷에 새 사진 경로를 저장한다.
    int updatePhoto(@Param("userId") long userId, @Param("clothesId") long clothesId,
            @Param("imageUrl") String imageUrl);

    // 선택한 옷과 같은 묶음의 활성 옷에 삭제 시각을 기록한다.
    int delete(@Param("userId") long userId, @Param("clothesId") long clothesId);
}
