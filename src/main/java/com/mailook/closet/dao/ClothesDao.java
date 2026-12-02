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

@Mapper 
public interface ClothesDao {
    // 옷 추가
    int insert(Clothes clothes);

    // 옷 2벌 이상 등록
    public int insertBatch(@Param("clothes") Clothes clothes, @Param("pieces") List<ClothesPieceCreateRequest> pieces);
    // 옷 수정
    int update(@Param("userId") long userId, @Param("clothesId") long clothesId,
            @Param("changes") ClothesUpdateRequest changes);

    public List<Clothes> findAllByUserId(
            @Param("userId") long userId,
            @Param("category") ClothesCategory category,
            @Param("storageStatus") StorageStatus storageStatus);

    Clothes findByUserIdAndClothesId(@Param("userId") long userId, @Param("clothesId") long clothesId);

    Long lockGroupRoot(@Param("userId") long userId, @Param("clothesId") long clothesId);

    List<OccasionTag> findTags(@Param("clothesId") long clothesId);

    int deleteTags(@Param("clothesId") long clothesId);

    int insertTags(@Param("clothesId") long clothesId, @Param("tags") List<OccasionTag> tags);

    int updateStorage(
            @Param("userId") long userId,
            @Param("clothesId") long clothesId,
            @Param("locationSpecified") boolean locationSpecified,
            @Param("storageLocationId") Long storageLocationId,
            @Param("storageStatus") StorageStatus storageStatus);

    int updateClassification(
            @Param("userId") long userId,
            @Param("clothesId") long clothesId,
            @Param("imageUrl") String imageUrl,
            @Param("result") ClothesClassification result);

    int updatePhoto(@Param("userId") long userId, @Param("clothesId") long clothesId,
            @Param("imageUrl") String imageUrl);

    // soft 형식으로 삭제 처리
    int delete(@Param("userId") long userId, @Param("clothesId") long clothesId);
}
