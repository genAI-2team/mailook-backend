package com.mailook.user.me.entity;

import com.mailook.user.entity.Login;
import lombok.extern.slf4j.Slf4j;

/** public.users의 공통 필드를 Login에서 재사용한다. 비밀번호는 응답 DTO에 포함하지 않는다. */
@Slf4j
public class Account extends Login {
}
