package com.mailook.user.me.dao;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import com.mailook.user.me.entity.Account;

@Mapper
public interface AccountDAO {
    Account selectForUpdate(@Param("userId") Long userId);
    int updateNickname(@Param("userId") Long userId, @Param("nickname") String nickname);
    int updatePassword(@Param("userId") Long userId, @Param("password") String password);
    int withdraw(@Param("userId") Long userId);
}
