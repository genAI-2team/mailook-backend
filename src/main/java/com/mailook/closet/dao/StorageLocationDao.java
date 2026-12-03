package com.mailook.closet.dao;

import java.util.List;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import com.mailook.closet.entity.StorageLocation;

/** 사용자별 보관 위치와 위치에 연결된 옷을 관리하는 MyBatis 인터페이스다. */
@Mapper
public interface StorageLocationDao {

    // 사용자의 새 보관 위치를 등록하고 등록된 행 수를 반환한다.
    public int insert(StorageLocation location);

    // 삭제되지 않은 사용자의 보관 위치를 등록 순서로 조회한다.
    public List<StorageLocation> findAllByUserId(@Param("userId") Long userId);

    // 삭제되지 않은 사용자의 보관 위치를 조회한다. 해당 위치가 없으면 null을 반환한다.
    public StorageLocation findById(@Param("userId") Long userId,
            @Param("storageLocationId") Long storageLocationId);

    // 사용자에게 속한 활성 보관 위치의 이름을 수정하고 수정된 행 수를 반환한다.
    public int update(@Param("userId") Long userId,
            @Param("storageLocationId") Long storageLocationId,
            @Param("name") String name);

    // 보관 위치의 삭제 시각을 기록하고 변경된 행 수를 반환한다.
    public int delete(@Param("userId") Long userId,
            @Param("storageLocationId") Long storageLocationId);

    // 활성 보관 위치별 옷 수와 위치가 지정되지 않은 옷의 수를 함께 조회한다.
    public List<StorageLocation> findAllWithClothesCount(
            @Param("userId") long userId, @Param("unassignedName") String unassignedName);

    // 활성 보관 위치 한 곳의 이름과 삭제되지 않은 옷의 수를 조회한다.
    public StorageLocation findWithClothesCount(@Param("userId") long userId,
            @Param("storageLocationId") long storageLocationId);

    // 삭제한 위치에 연결된 옷의 보관 위치 ID를 null로 바꾼다.
    public int clearClothesLocation(@Param("userId") long userId, @Param("storageLocationId") long storageLocationId);
}
