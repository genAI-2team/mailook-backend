package com.mailook.closet.enums;

import java.util.List;

public enum ClothesCategory {
    OUTER("코트", "패딩"),
    TOP("니트", "셔츠", "반팔"),
    BOTTOM("청바지", "슬랙스"),
    SHOES("운동화", "부츠"),
    ACCESSORY("목도리", "장갑"),
    CARRY_ITEM("우산", "손난로");

    public static final String OTHER_SUB_TYPE = "기타";

    private final List<String> subTypes;

    ClothesCategory(String... subTypes) {
        this.subTypes = List.of(subTypes);
    }

    public List<String> getSubTypes() {
        return subTypes;
    }

    public String normalizeSubType(String subType) {
        return subType != null && subTypes.contains(subType.strip()) ? subType.strip() : OTHER_SUB_TYPE;
    }
}
