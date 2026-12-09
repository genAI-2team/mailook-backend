package com.mailook.closet.service;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.net.URLConnection;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import com.mailook.ai.classify.ClothesClassifier;
import com.mailook.closet.dao.ClothesDao;
import com.mailook.closet.dao.StorageLocationDao;
import com.mailook.closet.dto.ClothesClassification;
import com.mailook.closet.dto.ClothesPieceLocationRequest;
import com.mailook.closet.entity.Clothes;
import com.mailook.closet.enums.ClothesCategory;
import com.mailook.closet.enums.OccasionTag;
import com.mailook.closet.enums.StorageStatus;
import com.mailook.global.exception.BusinessException;
import com.mailook.global.exception.ErrorCode;
import com.mailook.util.ImageCompressionUtil;
import com.mailook.warmth.service.WarmthReferenceService;

/** 사용자별 옷 목록과 사진을 조회하고, 새 옷을 사진 및 보관 위치와 함께 등록한다. */
@Service
public class ClothesService {
    private static final Logger log = LoggerFactory.getLogger(ClothesService.class);
    private static final String TEMP_PHOTO_URL = "/images/login-outfit.png";
    private static final String UUID_PATTERN = "[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}";
    private static final Pattern PHOTO_KEY_SUFFIX = Pattern.compile(
            "(?:" + UUID_PATTERN + "/)?(?!\\.{1,2}$)[^/\\\\\\p{Cc}]+");

    private final ClothesDao clothesDao; // 옷과 사진 저장 경로를 조회하고 등록한다.
    private final StorageLocationDao storageDao; // 보관 위치가 사용자 소유인지 확인한다.
    private final ClothesClassifier clothesClassifier;

    private final R2StorageService r2StorageService;

    private final ImageCompressionUtil imageCompressionUtil;

    private final WarmthReferenceService warmthReferenceService; // AI clo를 근거 문서 값으로 바꾼다.

    public ClothesService(
            ClothesDao clothesDao,
            StorageLocationDao storageDao,
            ClothesClassifier clothesClassifier,
            R2StorageService r2StorageService,
            ImageCompressionUtil imageCompressionUtil,
            WarmthReferenceService warmthReferenceService) {

        this.clothesDao = clothesDao;
        this.storageDao = storageDao;
        this.clothesClassifier = clothesClassifier;

        this.r2StorageService = r2StorageService;
        this.imageCompressionUtil = imageCompressionUtil;
        this.warmthReferenceService = warmthReferenceService;
    }

    /** 카테고리와 보관 상태로 사용자의 옷을 페이지 단위로 조회한다. */
    public List<Clothes> findAll(long userId, ClothesCategory category, StorageStatus storageStatus,
            int limit, int offset) {
        List<Clothes> clothes = clothesDao.findAllByUserId(userId, category, storageStatus, limit, offset);
        return clothes == null ? List.of() : clothes;
    }

    /** 같은 조건의 옷 묶음 수. */
    public long count(long userId, ClothesCategory category, StorageStatus storageStatus) {
        return clothesDao.countByUserId(userId, category, storageStatus);
    }

    /** 저장된 객체 키를 공개 주소로 바꾼다. 목록·상세의 imageUrl이 이 주소를 쓴다. 사진이 없으면 null이다. */
    public String displayPhotoUrl(Clothes clothes) {
        String key = clothes.getImageUrl();
        if (key == null || key.isBlank()) {
            return null;
        }
        return isOwnedPhotoKey(clothes.getUserId(), key)
                ? r2StorageService.publicUrl(key)
                : TEMP_PHOTO_URL;
    }

    // 의류와 사진 키가 모두 로그인 사용자 소유인지 확인한 뒤 원본을 읽습니다.
    byte[] readPhotoForTryOn(long userId, long clothesId) {
        String key = findOwned(userId, clothesId).getImageUrl();
        if (!isOwnedPhotoKey(userId, key)) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "옷 사진이 등록된 의류를 선택해 주세요.", null);
        }
        return r2StorageService.readPhoto(key);
    }

    private boolean isOwnedPhotoKey(long userId, String key) {
        String prefix = "clothes/" + userId + "/";
        return key != null && key.startsWith(prefix)
                && PHOTO_KEY_SUFFIX.matcher(key.substring(prefix.length())).matches();
    }

    // 보관 위치 한 곳의 옷 벌 수. 위치 id가 null이면 지정 없음이다.
    public long countAtLocation(long userId, Long storageLocationId) {
        return clothesDao.countAtLocation(userId, storageLocationId);
    }

    // 지운 보관 위치에 있던 옷을 지정 없음으로 바꾼다. 보관 위치 삭제 트랜잭션 안에서 부른다.
    public void clearLocation(long userId, long storageLocationId) {
        clothesDao.clearLocation(userId, storageLocationId);
    }

    // 이 옷과 같은 묶음의 모든 벌(등록 순). 상세 화면이 벌 수와 벌별 위치를 보여줄 때 쓴다.
    public List<Clothes> findGroupPieces(long userId, long clothesId) {
        return clothesDao.findGroupPieces(userId, clothesId);
    }

    /** 이 옷 묶음의 상황 태그. */
    public List<OccasionTag> findTags(Clothes clothes) {
        long ownerId = clothes.getSameGroupId() == null ? clothes.getClothesId() : clothes.getSameGroupId();
        List<OccasionTag> tags = clothesDao.findTags(ownerId);
        return tags == null ? List.of() : tags;
    }

    /** 옷 정보, 태그, 사진, 같은 묶음 추가를 한 트랜잭션에서 반영한다. */
    @Transactional
    public Clothes updateClothes(long userId, long clothesId, Clothes changes, boolean hasClothesInfo,
            List<OccasionTag> tags, List<Long> pieceLocations,
            ClothesClassification photoClassification, MultipartFile image,
            List<ClothesPieceLocationRequest> groupPieces, List<Long> removedPieceIds) {
        if (photoClassification != null) {
            try {
                clothesClassifier.checkAndAdjust(photoClassification);
            } catch (IllegalStateException exception) {
                throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "사진 분류 결과를 확인해 주세요.", exception);
            }
        }
        if (tags != null) {
            replaceTags(userId, clothesId, tags);
        }
        // 수정 화면은 보관 위치·상태를 늘 보낸다. 위치가 null이면 지정 없음으로 저장한다.
        if (!hasClothesInfo) {
            changes.setUserId(userId);
            changes.setClothesId(clothesId);
            updatePieceStorage(changes);
        } else {
            changes.setUserId(userId);
            changes.setClothesId(clothesId);
            validateStorageLocation(userId, changes.getStorageLocationId());
            if (clothesDao.update(changes) == 0) {
                throw new BusinessException(ErrorCode.CLOTHES_NOT_FOUND, null);
            }
        }
        // 수정에서 새 사진을 보낸 경우에만 교체한다. 커밋된 뒤에 묶음이 쓰던 기존 객체를 지운다.
        if (image != null) {
            String previousKey = findOwned(userId, clothesId).getImageUrl();
            String key = uploadPhoto(userId, image);
            if (clothesDao.updatePhoto(userId, clothesId, key) == 0) {
                throw new BusinessException(ErrorCode.CLOTHES_NOT_FOUND, null);
            }
            if (!key.equals(previousKey)) {
                deletePhotoAfterCommit(userId, previousKey);
            }
            if (photoClassification != null) {
                saveClassification(userId, clothesId, key, photoClassification);
            }
        }
        // 같은 묶음의 다른 벌 위치도 같은 트랜잭션에서 바꾼다. 새 벌을 붙이기 전에 해서 새 벌은 건드리지 않는다.
        if (groupPieces != null) {
            updateGroupPieceLocations(userId, clothesId, groupPieces);
        }
        if (removedPieceIds != null && !removedPieceIds.isEmpty()) {
            removeGroupPieces(userId, clothesId, removedPieceIds);
        }
        if (pieceLocations != null) {
            copyClothes(userId, clothesId, pieceLocations);
        }
        return findOwned(userId, clothesId);
    }

    /**
     * 같은 옷 묶음이 공유하는 상황 태그를 중복 없이 교체한다. 빈 목록을 보내면 태그를 모두 지워 일상으로 둔다.
     */
    @Transactional
    public void replaceTags(long userId, long clothesId, List<OccasionTag> tags) {
        if (tags == null || tags.stream().anyMatch(Objects::isNull)) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "상황 태그 목록을 확인해 주세요.", null);
        }
        Long tagOwner = clothesDao.findGroupRoot(userId, clothesId);
        if (tagOwner == null) {
            throw new BusinessException(ErrorCode.CLOTHES_NOT_FOUND, null);
        }
        EnumSet<OccasionTag> uniqueTags = EnumSet.noneOf(OccasionTag.class);
        uniqueTags.addAll(tags);
        List<OccasionTag> savedTags = List.copyOf(uniqueTags);
        clothesDao.deleteTags(tagOwner);
        if (!savedTags.isEmpty()) {
            clothesDao.insertTags(tagOwner, savedTags);
        }
    }

    // 수정(PUT)에서 옷 정보 없이 온 요청의 보관 위치·상태를 고른 한 벌에 저장한다.
    private void updatePieceStorage(Clothes changes) {
        validateStorageLocation(changes.getUserId(), changes.getStorageLocationId());
        if (clothesDao.updateStorage(changes) == 0) {
            throw new BusinessException(ErrorCode.CLOTHES_NOT_FOUND, null);
        }
    }

    // 같은 묶음의 다른 벌 보관 위치를 바꾼다. 이 옷과 같은 묶음이 아닌 벌이면 404다.
    @Transactional
    public void updateGroupPieceLocations(long userId, long clothesId, List<ClothesPieceLocationRequest> groupPieces) {
        Set<Long> groupIds = new HashSet<>();
        for (Clothes piece : clothesDao.findGroupPieces(userId, clothesId)) {
            groupIds.add(piece.getClothesId());
        }
        for (ClothesPieceLocationRequest piece : groupPieces) {
            if (piece == null || piece.getClothesId() == null || !groupIds.contains(piece.getClothesId())) {
                throw new BusinessException(ErrorCode.CLOTHES_NOT_FOUND, null);
            }
            validateStorageLocation(userId, piece.getStorageLocationId());
            clothesDao.updateLocation(userId, piece.getClothesId(), piece.getStorageLocationId());
        }
    }

    // '몇 벌'을 줄일 때 같은 묶음의 벌을 한 벌씩 지운다(soft delete). 사진은 묶음이 같이 쓰므로 지우지 않는다.
    // 지금 수정 중인 벌과 묶음의 처음 벌(태그가 붙은 대표)은 지울 수 없다.
    private void removeGroupPieces(long userId, long clothesId, List<Long> removedPieceIds) {
        List<Clothes> group = clothesDao.findGroupPieces(userId, clothesId);
        Set<Long> groupIds = new HashSet<>();
        for (Clothes piece : group) {
            groupIds.add(piece.getClothesId());
        }
        Long rootId = group.isEmpty() ? null : group.getFirst().getClothesId();
        for (Long pieceId : removedPieceIds) {
            if (pieceId == null || !groupIds.contains(pieceId)) {
                throw new BusinessException(ErrorCode.CLOTHES_NOT_FOUND, null);
            }
            if (pieceId == clothesId || pieceId.equals(rootId)) {
                throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "이 벌은 여기서 뺄 수 없어요.", null);
            }
            if (clothesDao.deletePiece(userId, pieceId) == 0) {
                throw new BusinessException(ErrorCode.CLOTHES_NOT_FOUND, null);
            }
        }
    }

    // 옷 한 벌의 보관 상태만 바꾼다. 보관 위치는 그대로 둔다.
    @Transactional
    public Clothes updateStatus(long userId, long clothesId, StorageStatus storageStatus) {
        if (clothesDao.updateStatus(userId, clothesId, storageStatus) == 0) {
            throw new BusinessException(ErrorCode.CLOTHES_NOT_FOUND, null);
        }
        return findOwned(userId, clothesId);
    }

    // 같은 묶음에 벌을 추가한다. 위치 목록은 필수이고, null은 지정 없음이다.
    @Transactional
    public Long copyClothes(long userId, long clothesId, List<Long> pieceLocations) {
        if (pieceLocations == null || pieceLocations.isEmpty()) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "추가할 옷의 보관 위치 목록을 보내 주세요.", null);
        }
        Clothes clothes = findOwned(userId, clothesId);
        if (clothes.getSameGroupId() == null) {
            clothes.setSameGroupId(clothes.getClothesId());
        }
        for (Long locationId : pieceLocations) {
            validateStorageLocation(userId, locationId);
        }
        return insertPieces(clothes, pieceLocations);
    }

    /** 사용자 소유의 삭제되지 않은 옷을 조회한다. */
    public Clothes findOwned(long userId, long clothesId) {
        Clothes clothes = clothesDao.findByUserIdAndClothesId(userId, clothesId);
        if (clothes == null) {
            throw new BusinessException(ErrorCode.CLOTHES_NOT_FOUND, null);
        }
        return clothes;
    }

    /** 등록 전 미리보기용으로 첨부 사진을 AI에 보내고, 결과만 반환한다. */
    public ClothesClassification classifyClothes(MultipartFile image) {
        MediaType contentType = MediaType.parseMediaType(validatePhoto(image));

        try {
            // 백엔드 이미지 조건부 압축
            byte[] compressedImage = imageCompressionUtil.compressImage(image);

            // JPEG로 변환된 경우 이미지 형식 변경
            if (compressedImage.length >= 3
                    && (compressedImage[0] & 0xFF) == 0xFF
                    && (compressedImage[1] & 0xFF) == 0xD8
                    && (compressedImage[2] & 0xFF) == 0xFF) {

                contentType = MediaType.IMAGE_JPEG;
            }

            // 압축 전후 용량 확인
            log.info("AI 분석 이미지 용량: {} KiB -> {} KiB",
                    image.getSize() / 1024.0,
                    compressedImage.length / 1024.0);

            // 압축된 이미지로 LLM 호출
            ClothesClassification result = clothesClassifier.classify(
                    contentType, compressedImage);

            // 보온 근거 RAG: 근거 문서를 찾아 clo를 그 값으로 바꾼다. 실패하면 AI 추정값을 둔다.
            warmthReferenceService.applyReference(result);
            return result;

        } catch (IOException exception) {
            throw new BusinessException(
                    ErrorCode.INVALID_INPUT_VALUE,
                    "옷 사진을 읽을 수 없습니다.",
                    exception);
        }
    }

    private int saveClassification(long userId, long clothesId, String imageUrl, ClothesClassification result) {
        Clothes clothes = new Clothes();
        clothes.setUserId(userId);
        clothes.setClothesId(clothesId);
        clothes.setImageUrl(imageUrl);
        clothes.setName(result.getName());
        clothes.setCategory(result.getCategory());
        clothes.setSubType(result.getSubType());
        clothes.setMaterial(result.getMaterial());
        clothes.setClo(result.getClo());
        clothes.setNeckCover(result.isNeckCover());
        clothes.setLayerable(result.isLayerable());
        clothes.setWinterItem(result.getWinterItem());
        clothes.setBreathability(result.getBreathability());
        return clothesDao.updateClassification(clothes);
    }

    /** 같은 옷 여러 벌은 업로드한 사진 파일 하나를 공유한다. */
    @Transactional
    public void createClothes(long userId, Clothes clothes, List<Long> pieceLocations,
            List<OccasionTag> tags, MultipartFile image) {
        clothes.setUserId(userId);
        if (pieceLocations == null) {
            validateStorageLocation(userId, clothes.getStorageLocationId());
        } else {
            if (pieceLocations.size() < 2) {
                throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "등록할 옷을 두 벌 이상 입력해 주세요.", null);
            }
            for (Long locationId : pieceLocations) {
                validateStorageLocation(userId, locationId);
            }
        }
        clothes.setImageUrl(uploadPhoto(userId, image));
        Long firstClothesId;
        if (pieceLocations == null) {
            clothesDao.insert(clothes);
            firstClothesId = clothes.getClothesId();
        } else {
            firstClothesId = insertPieces(clothes, pieceLocations);
        }
        if (tags != null && !tags.isEmpty()) {
            replaceTags(userId, firstClothesId, tags);
        }
    }

    /**
     * 등록·교체 사진을 저장한다.
     * JPG, PNG, GIF, WEBP를 받는다. GIF처럼 움직이는 사진은 첫 장면만 읽고 애니메이션은 남기지 않는다.
     * 받은 사진은 WebP로 압축한 뒤 clothes/{사용자}/{UUID}.webp 로 올린다.
     * DB에는 객체 키만 두고, 목록과 상세의 imageUrl은 이 키의 공개 주소다.
     * DB 저장이 롤백되면 방금 올린 객체를 지운다.
     */
    private String uploadPhoto(long userId, MultipartFile image) {
        validatePhoto(image);
        byte[] webp;
        try {
            webp = imageCompressionUtil.compressToWebp(image);
        } catch (IOException exception) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "옷 사진을 저장할 수 없습니다.", exception);
        }
        String key = r2StorageService.upload(userId, webp);
        // DB 저장 작업이 진행 중이면, 그 작업이 끝난 뒤 실행할 정리 코드를 등록한다.
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    // DB 변경이 취소(롤백)되어도 R2에 올린 사진은 남으므로 직접 지운다.
                    if (status == STATUS_ROLLED_BACK) {
                        deletePhotoQuietly(key);
                    }
                }
            });
        }
        // 호출한 곳에서 이 경로를 옷의 사진 정보로 DB에 저장한다.
        return key;
    }

    /** 파일 앞부분으로 JPG, PNG, GIF, WEBP인지 확인한다. GIF도 받지만 저장할 때는 첫 장면만 쓴다. */
    private String validatePhoto(MultipartFile image) {
        // 업로드한 사진이 비어 있는지 먼저 확인한다.
        if (image == null || image.isEmpty()) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "옷 사진을 첨부해 주세요.", null);
        }

        // 파일의 첫 바이트를 읽어 실제 이미지 형식을 확인한다.
        String contentType;
        try (var input = new BufferedInputStream(image.getInputStream())) {
            // JPEG와 WEBP는 앞 바이트로 먼저 확인한다.
            // 표준 감지기(guessContentTypeFromStream)는 일부 JPEG를 놓치고, "RIFF"로 시작하는 WEBP를 audio/x-wav로 판정한다.
            input.mark(12);
            byte[] header = input.readNBytes(12);
            input.reset();
            if (header.length >= 3
                    && (header[0] & 0xFF) == 0xFF
                    && (header[1] & 0xFF) == 0xD8
                    && (header[2] & 0xFF) == 0xFF) {
                contentType = "image/jpeg";
            } else if (header.length >= 12
                    && header[0] == 'R' && header[1] == 'I' && header[2] == 'F' && header[3] == 'F'
                    && header[8] == 'W' && header[9] == 'E' && header[10] == 'B' && header[11] == 'P') {
                contentType = "image/webp";
            } else {
                contentType = URLConnection.guessContentTypeFromStream(input);
            }
        } catch (IOException exception) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "옷 사진을 읽을 수 없습니다.", exception);
        }
        if (!"image/jpeg".equals(contentType) && !"image/png".equals(contentType)
                && !"image/gif".equals(contentType) && !"image/webp".equals(contentType)) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "지원하지 않는 사진 형식이에요. JPG, PNG, GIF, WEBP 파일만 올릴 수 있어요.", null);
        }
        return contentType;
    }

    // 한 벌에 한 줄이다. 첫 벌의 id가 묶음 id가 되고, 같은 묶음의 다음 벌은 그 id를 넣는다.
    private Long insertPieces(Clothes template, List<Long> pieceLocations) {
        Long groupId = template.getSameGroupId();
        Long firstId = null;
        for (Long locationId : pieceLocations) {
            Clothes row = new Clothes();
            row.setUserId(template.getUserId());
            row.setName(template.getName());
            row.setCategory(template.getCategory());
            row.setSubType(template.getSubType());
            row.setMaterial(template.getMaterial());
            row.setClo(template.getClo());
            row.setBreathability(template.getBreathability());
            row.setNeckCover(template.isNeckCover());
            row.setLayerable(template.isLayerable());
            row.setWinterItem(template.getWinterItem());
            row.setStorageStatus(template.getStorageStatus());
            row.setImageUrl(template.getImageUrl());
            row.setUserEdited(template.isUserEdited());
            row.setStorageLocationId(locationId);
            row.setSameGroupId(groupId);
            clothesDao.insert(row);
            if (groupId == null) {
                groupId = row.getClothesId();
            }
            if (firstId == null) {
                firstId = row.getClothesId();
            }
        }
        return firstId;
    }

    /** 위치가 지정된 경우에만 해당 사용자의 삭제되지 않은 위치인지 확인한다. */
    private void validateStorageLocation(long userId, Long locationId) {
        if (locationId != null && storageDao.findById(userId, locationId) == null) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "보관 위치를 확인해 주세요.", null);
        }
    }

    /** 같은 옷 묶음을 논리 삭제하고, 커밋된 뒤에 묶음이 쓰던 클라우드 사진을 지운다. */
    @Transactional
    public void deleteClothes(long userId, long clothesId) {
        String key = findOwned(userId, clothesId).getImageUrl();
        if (clothesDao.delete(userId, clothesId) == 0) {
            throw new BusinessException(ErrorCode.CLOTHES_NOT_FOUND, null);
        }
        deletePhotoAfterCommit(userId, key);
    }

    // 같은 묶음이 이 키를 더 쓰지 않게 된 뒤에만 지운다. 롤백되면 기존 사진을 남긴다.
    private void deletePhotoAfterCommit(long userId, String key) {
        if (!isOwnedPhotoKey(userId, key)) {
            return;
        }
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            deletePhotoQuietly(key);
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status == STATUS_COMMITTED) {
                    deletePhotoQuietly(key);
                }
            }
        });
    }

    private void deletePhotoQuietly(String key) {
        try {
            r2StorageService.delete(key);
        } catch (RuntimeException exception) {
            log.warn("Failed to delete R2 photo {}", key, exception);
        }
    }
}
