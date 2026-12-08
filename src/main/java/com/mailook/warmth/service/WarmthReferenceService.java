package com.mailook.warmth.service;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import com.mailook.ai.warmth.WarmthReferenceSelector;
import com.mailook.closet.dto.ClothesClassification;
import com.mailook.closet.enums.ClothesCategory;
import com.mailook.warmth.dto.WarmthReference;

import lombok.extern.slf4j.Slf4j;

// 보온 근거 RAG.
// 1. 서버가 켜질 때 resources/warmth/garment-references.csv를 vector_store에 등록한다(내용이 같으면 건너뜀).
// 2. AI가 사진을 분류한 뒤, 그 결과로 근거 문서를 검색하고 LLM이 하나를 고르면 그 문서의 clo로 바꾼다.
// 검색·선택이 실패하면 AI가 추정한 clo를 그대로 둔다. 분류 자체는 실패하지 않는다.
@Slf4j
@Service
public class WarmthReferenceService {

    private static final String CSV_PATH = "warmth/garment-references.csv";
    private static final String DATASET = "garment-references";
    private static final int TOP_K = 8;

    private final VectorStore vectorStore;
    private final JdbcTemplate jdbcTemplate;
    private final WarmthReferenceSelector selector;
    private final boolean ingestEnabled;

    public WarmthReferenceService(VectorStore vectorStore, JdbcTemplate jdbcTemplate,
            WarmthReferenceSelector selector,
            @Value("${warmth.reference.ingest:true}") boolean ingestEnabled) {
        this.vectorStore = vectorStore;
        this.jdbcTemplate = jdbcTemplate;
        this.selector = selector;
        this.ingestEnabled = ingestEnabled;
    }

    // ##### 등록 #####

    // 서버가 뜬 뒤 기준표를 등록한다. 실패해도 서버는 계속 뜬다.
    @EventListener(ApplicationReadyEvent.class)
    public void ingestOnStartup() {
        if (!ingestEnabled) {
            log.info("보온 근거 등록 꺼짐 (warmth.reference.ingest=false)");
            return;
        }
        try {
            ingest();
        } catch (RuntimeException | IOException exception) {
            log.warn("보온 근거 등록 실패. 분류는 AI 추정 clo로 계속한다. exception={} message={}",
                    exception.getClass().getSimpleName(), exception.getMessage());
        }
    }

    // CSV를 읽어 vector_store에 넣는다. 같은 내용이 이미 있으면 건너뛴다.
    public void ingest() throws IOException {
        byte[] csv;
        try (InputStream input = new ClassPathResource(CSV_PATH).getInputStream()) {
            csv = input.readAllBytes();
        }
        // 팀원마다 줄바꿈(CRLF/LF)이 달라도 같은 해시가 나오게 맞춘다. DB를 같이 쓰므로 해시가 갈리면 매번 다시 등록된다.
        String text = new String(csv, StandardCharsets.UTF_8).replace("\r\n", "\n");
        String hash = sha256(text.getBytes(StandardCharsets.UTF_8));
        List<Document> documents = toDocuments(text, hash);

        // 같은 해시의 문서가 기준표 건수만큼 다 있을 때만 건너뛴다. 중간에 끊겨 일부만 들어갔으면 다시 넣는다.
        Integer saved = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM vector_store WHERE metadata->>'datasetHash' = ?",
                Integer.class, hash);
        if (saved != null && saved == documents.size()) {
            log.info("보온 근거 등록 건너뜀: 같은 내용이 이미 있음 ({}건, hash={})", saved, hash.substring(0, 12));
            return;
        }

        long startedAt = System.nanoTime();
        // 예전 버전 기준표는 지우고 새로 넣는다.
        vectorStore.delete("dataset == '" + DATASET + "'");
        vectorStore.add(documents);
        log.info("보온 근거 등록 완료 {}건 elapsedMs={} hash={}", documents.size(),
                TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedAt), hash.substring(0, 12));
    }

    // CSV 한 줄을 Document 하나로 만든다. clo가 비어 있는 줄은 넣지 않는다.
    private List<Document> toDocuments(String csv, String hash) {
        List<List<String>> rows = parseCsv(csv);
        List<String> header = rows.getFirst();
        List<Document> documents = new ArrayList<>();
        for (List<String> values : rows.subList(1, rows.size())) {
            Map<String, String> row = new HashMap<>();
            for (int i = 0; i < header.size() && i < values.size(); i++) {
                row.put(header.get(i), values.get(i));
            }
            if (row.getOrDefault("clo", "").isBlank()) {
                continue;
            }

            // 검색에 쓰는 본문: 이름, 설명, 분류
            String text = "%s / %s. %s. 분류 %s, 종류 %s".formatted(
                    row.get("nameKo"), row.get("nameEn"), row.get("description"),
                    row.get("category"), row.getOrDefault("subType", ""));

            Map<String, Object> metadata = new HashMap<>();
            metadata.put("dataset", DATASET);
            metadata.put("datasetHash", hash);
            metadata.put("referenceId", row.get("id"));
            metadata.put("category", row.get("category"));
            metadata.put("subType", row.getOrDefault("subType", ""));
            metadata.put("name", row.get("nameKo") + " / " + row.get("nameEn"));
            metadata.put("clo", Double.parseDouble(row.get("clo")));
            metadata.put("measure", row.getOrDefault("measure", ""));
            metadata.put("source", row.get("source"));
            metadata.put("sourceRef", row.getOrDefault("sourceRef", ""));
            metadata.put("priority", Integer.parseInt(row.get("priority")));

            // id를 고정해 두면 같은 줄은 항상 같은 문서가 된다.
            String id = UUID.nameUUIDFromBytes((DATASET + ":" + row.get("id")).getBytes(StandardCharsets.UTF_8))
                    .toString();
            documents.add(Document.builder().id(id).text(text).metadata(metadata).build());
        }
        return documents;
    }

    // ##### 검색과 적용 #####

    // AI 분류 결과의 clo를 근거 문서의 값으로 바꾼다.
    // 소지품이거나, 근거를 못 찾거나, 중간에 실패하면 AI 추정값을 그대로 둔다.
    public void applyReference(ClothesClassification result) {
        if (result == null || result.getCategory() == null
                || result.getCategory() == ClothesCategory.CARRY_ITEM || result.getClo() == null) {
            return;
        }
        long startedAt = System.nanoTime();
        try {
            List<WarmthReference> candidates = search(result);
            long searchedAt = System.nanoTime();
            log.info("보온 근거 후보 {}", candidates.stream().map(WarmthReference::getReferenceId).toList());
            if (candidates.isEmpty()) {
                log.info("보온 근거 없음: 검색 결과 0건. AI 추정 clo 유지 aiClo={}", result.getClo());
                return;
            }

            WarmthReference picked = selector.select(result, candidates);
            long selectedAt = System.nanoTime();
            if (picked == null) {
                log.info("보온 근거 없음: 맞는 근거를 고르지 않음. AI 추정 clo 유지 aiClo={} searchMs={} selectMs={}",
                        result.getClo(),
                        TimeUnit.NANOSECONDS.toMillis(searchedAt - startedAt),
                        TimeUnit.NANOSECONDS.toMillis(selectedAt - searchedAt));
                return;
            }

            BigDecimal aiClo = result.getClo();
            result.setClo(BigDecimal.valueOf(picked.getClo()).setScale(2, RoundingMode.HALF_UP));
            log.info("보온 근거 적용 referenceId={} source={} aiClo={} referenceClo={} searchMs={} selectMs={}",
                    picked.getReferenceId(), picked.getSource(), aiClo, result.getClo(),
                    TimeUnit.NANOSECONDS.toMillis(searchedAt - startedAt),
                    TimeUnit.NANOSECONDS.toMillis(selectedAt - searchedAt));
        } catch (RuntimeException exception) {
            log.warn("보온 근거 적용 실패. AI 추정 clo 유지 aiClo={} exception={} message={}",
                    result.getClo(), exception.getClass().getSimpleName(), exception.getMessage());
        }
    }

    // 분류 결과로 근거 문서를 찾는다. 같은 분류(상의, 겉옷 ...) 안에서 가까운 8건이다.
    // 분류를 거르지 않으면 '플리스 패딩'처럼 소재 단어에 끌려 다른 분류가 후보를 채우는 일이 있었다.
    public List<WarmthReference> search(ClothesClassification result) {
        String query = "%s. 분류 %s, 종류 %s, 소재 %s".formatted(
                result.getName(), result.getCategory().name(), result.getSubType(),
                materialLabel(result));
        List<Document> documents = vectorStore.similaritySearch(SearchRequest.builder()
                .query(query)
                .topK(TOP_K)
                .filterExpression("dataset == '" + DATASET + "' && category == '" + result.getCategory().name() + "'")
                .build());
        if (documents == null) {
            return List.of();
        }
        return documents.stream().map(WarmthReferenceService::toReference).toList();
    }

    private static WarmthReference toReference(Document document) {
        Map<String, Object> metadata = document.getMetadata();
        return new WarmthReference(
                String.valueOf(metadata.get("referenceId")),
                String.valueOf(metadata.get("category")),
                String.valueOf(metadata.getOrDefault("subType", "")),
                String.valueOf(metadata.get("name")),
                document.getText(),
                toDouble(metadata.get("clo")),
                String.valueOf(metadata.get("source")),
                String.valueOf(metadata.getOrDefault("sourceRef", "")),
                (int) toDouble(metadata.get("priority")),
                document.getScore() == null ? 0 : document.getScore());
    }

    // JSON 메타데이터의 숫자는 Integer, Double, String 중 하나로 돌아올 수 있다.
    private static double toDouble(Object value) {
        if (value instanceof Number number) {
            return number.doubleValue();
        }
        return Double.parseDouble(String.valueOf(value));
    }

    private static String materialLabel(ClothesClassification result) {
        if (result.getMaterial() == null) {
            return "";
        }
        return switch (result.getMaterial()) {
            case COTTON_JERSEY -> "면 저지";
            case DENIM -> "데님";
            case KNIT_WOOL -> "니트, 울";
            case PADDED -> "패딩, 다운";
            case LEATHER_SUEDE -> "가죽, 스웨이드";
            case FLEECE_FUR -> "플리스, 퍼";
            case CORDUROY_VELVET -> "코듀로이, 벨벳";
            case LINEN -> "린넨";
            case WOVEN_NYLON -> "나일론 직물";
            case CHIFFON_LACE -> "시폰, 레이스";
            case TWEED -> "트위드";
            case CANVAS -> "캔버스";
            case MESH -> "메쉬";
            case RUBBER -> "러버";
            case METAL -> "메탈";
            case PLASTIC -> "플라스틱";
            case ETC -> "";
        };
    }

    // ##### CSV #####

    // 따옴표 안의 쉼표와 "" 이스케이프를 처리하는 간단한 CSV 파서. 줄바꿈은 따옴표 밖에서만 나뉜다.
    static List<List<String>> parseCsv(String csv) {
        List<List<String>> rows = new ArrayList<>();
        List<String> row = new ArrayList<>();
        StringBuilder field = new StringBuilder();
        boolean quoted = false;
        String text = csv.startsWith("﻿") ? csv.substring(1) : csv;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (quoted) {
                if (c == '"' && i + 1 < text.length() && text.charAt(i + 1) == '"') {
                    field.append('"');
                    i++;
                } else if (c == '"') {
                    quoted = false;
                } else {
                    field.append(c);
                }
            } else if (c == '"') {
                quoted = true;
            } else if (c == ',') {
                row.add(field.toString());
                field.setLength(0);
            } else if (c == '\n' || c == '\r') {
                if (c == '\r' && i + 1 < text.length() && text.charAt(i + 1) == '\n') {
                    i++;
                }
                row.add(field.toString());
                field.setLength(0);
                if (!(row.size() == 1 && row.getFirst().isEmpty())) {
                    rows.add(row);
                }
                row = new ArrayList<>();
            } else {
                field.append(c);
            }
        }
        if (!field.isEmpty() || !row.isEmpty()) {
            row.add(field.toString());
            rows.add(row);
        }
        return rows;
    }

    private static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }
}
