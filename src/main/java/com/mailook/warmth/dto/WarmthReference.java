package com.mailook.warmth.dto;

import lombok.AllArgsConstructor;
import lombok.Getter;

// 보온 근거 문서 한 건. vector_store 검색 결과의 메타데이터를 옮긴 것이다.
// clo는 이 값만 쓴다. LLM은 이 중 하나를 고르기만 한다.
@Getter
@AllArgsConstructor
public class WarmthReference {
    private String referenceId; // CSV의 id (예: iso-thick-sweater)
    private String category;    // 서비스 분류 (TOP, OUTER ...)
    private String subType;     // 서비스 세부 종류. 범주 평균처럼 비어 있을 수 있다.
    private String name;        // 한국어 이름 / 영어 이름
    private String description; // 검색에 쓴 설명
    private double clo;         // 근거 보온력
    private String source;      // 출처 (pythermalcomfort, 국내 논문 ...)
    private String sourceRef;   // 출처 안의 위치 (표 번호, 항목 이름)
    private int priority;       // 1 표준 표, 2 국내 실측, 3 범주 평균, 4 팀 기준
    private double score;       // 검색 유사도
}
