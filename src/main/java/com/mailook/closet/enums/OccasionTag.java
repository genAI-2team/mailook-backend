package com.mailook.closet.enums;

public enum OccasionTag {
    HOME,   //[2026-12-11] 집에서 입는 옷(홈웨어). 이 태그 하나뿐인 옷은 추천에서 뺀다(RuleRecommender.isHomeOnly).
    OUTING, //외출복
    WORK,   //출근용
    SPORTS, //운동복 
    FORMAL  //격식 있는 자리. 태그가 없으면 일상(저장 안 함) (P1)
}
