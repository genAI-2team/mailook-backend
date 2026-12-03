package com.mailook.closet.service;

import java.math.BigDecimal;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.net.URLConnection;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.MediaTypeFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import com.mailook.ai.classify.ClothesClassifier;
import com.mailook.closet.dao.ClothesDao;
import com.mailook.closet.dao.StorageLocationDao;
import com.mailook.closet.dto.ClothesClassification;
import com.mailook.closet.dto.ClothesCreateRequest;
import com.mailook.closet.dto.ClothesListItem;
import com.mailook.closet.dto.ClothesPhotoResponse;
import com.mailook.closet.dto.ClothesPieceCreateRequest;
import com.mailook.closet.dto.ClothesUpdateRequest;
import com.mailook.closet.dto.StorageUpdateRequest;
import com.mailook.closet.entity.Clothes;
import com.mailook.closet.entity.StorageLocation;
import com.mailook.closet.enums.ClothesCategory;
import com.mailook.closet.enums.OccasionTag;
import com.mailook.closet.enums.StorageStatus;
import com.mailook.global.exception.BusinessException;
import com.mailook.global.exception.ErrorCode;

import lombok.extern.slf4j.Slf4j;

/** 사용자별 옷 목록과 사진을 조회하고, 새 옷을 사진 및 보관 위치와 함께 등록한다. */
@Service 

@Slf4j 
public class ClothesService {
    // 클라우드 주소를 내려주기 전까지 프런트의 public 폴더에 있는 이미지를 사용한다.
    private static final String TEMP_PHOTO_URL = "/images/login-outfit.png";
    private static final String LOCAL_PHOTO_PREFIX = "local-storage:";
    private static final Pattern PHOTO_KEY = Pattern.compile(
            "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");
    private static final Pattern PHOTO_FILENAME = Pattern.compile("photo-(?:[0-9]+|" + PHOTO_KEY + ")\\.(jpg|png|gif)");

    private final ClothesDao clothesDao; // 옷과 사진 저장 경로를 조회하고 등록한다.
    private final StorageLocationDao storageDao; // 보관 위치가 사용자 소유인지 확인한다.

    private final ClothesClassifier clothesClassifier;

    public ClothesService(ClothesDao clothesDao, StorageLocationDao storageDao,
            ClothesClassifier clothesClassifier) {
        this.clothesDao = clothesDao;
        this.storageDao = storageDao;
        this.clothesClassifier = clothesClassifier;
    }

    /** 카테고리와 보관 상태로 사용자의 옷을 조회해 목록 응답으로 변환한다. */
    public List<ClothesListItem> findAll(long userId, ClothesCategory category, StorageStatus storageStatus) {
        List<Clothes> clothes = clothesDao.findAllByUserId(userId, category, storageStatus);
        if (clothes.isEmpty()) {
            return List.of();
        }

        // 보관 위치는 한 번에 조회한 뒤 ID로 이름을 찾는다.
        Map<Long, String> locationNames = new HashMap<>();
        for (StorageLocation location : storageDao.findAllByUserId(userId)) {
            locationNames.put(location.getStorageLocationId(), location.getName());
        }
        List<ClothesListItem> items = new ArrayList<>(clothes.size());
        for (Clothes item : clothes) {
            items.add(new ClothesListItem(
                    item.getClothesId(),
                    item.getName(),
                    item.getCategory(),
                    item.getClo(),
                    displayPhotoUrl(item),
                    item.getStorageStatus(),
                    locationNames.get(item.getStorageLocationId())));
        }
        return items;
    }

    /** 저장된 사진 경로를 화면용 주소로 바꾼다. 클라우드 연결 시 이곳에서 표시할 URL을 만든다. */
    private String displayPhotoUrl(Clothes clothes) {
        String storedImagePath = clothes.getImageUrl();
        if (storedImagePath == null || storedImagePath.isBlank()) {
            return null;
        }
        if (browserPhotoKey(storedImagePath) != null) {
            return storedImagePath;
        }
        return storedPhotoPath(clothes.getUserId(), storedImagePath) == null
                ? TEMP_PHOTO_URL : "/api/clothes/" + clothes.getClothesId() + "/photo";
    }

    /** 브라우저에 저장된 사진 주소에서 저장 키를 추출한다. */
    private String browserPhotoKey(String imageUrl) {
        return imageUrl != null && imageUrl.startsWith(LOCAL_PHOTO_PREFIX)
                ? imageUrl.substring(LOCAL_PHOTO_PREFIX.length()) : null;
    }

    /** 사용자 소유의 옷을 조회해 보관 위치 이름과 화면용 사진 주소를 포함한 상세 응답을 만든다. */
    public Map<String, Object> findDetail(long userId, long clothesId) {
        Clothes clothes = findOwnedClothes(userId, clothesId);
        StorageLocation location = findStorageLocation(userId, clothes.getStorageLocationId());
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("clothesId", clothes.getClothesId());
        detail.put("name", clothes.getName());
        detail.put("category", clothes.getCategory());
        detail.put("subType", clothes.getSubType());
        detail.put("material", clothes.getMaterial());
        detail.put("clo", clothes.getClo());
        detail.put("neckCover", clothes.isNeckCover());
        detail.put("breathability", clothes.getBreathability());
        detail.put("storageLocationId", location == null ? null : location.getStorageLocationId());
        detail.put("storageLocationName", location == null ? null : location.getName());
        detail.put("storageStatus", clothes.getStorageStatus());
        detail.put("imageUrl", displayPhotoUrl(clothes));
        detail.put("userEdited", clothes.isUserEdited());
        detail.put("tags", clothesDao.findTags(clothes.getSameGroupId() == null
                ? clothes.getClothesId() : clothes.getSameGroupId()));
        return detail;
    }

    /** 사진 파일 없이 옷 정보를 수정한다. */
    @Transactional
    public Map<String, Object> updateClothes(long userId, long clothesId, ClothesUpdateRequest request) {
        return updateClothes(userId, clothesId, request, null);
    }

    /** 요청에 따라 옷 정보와 태그를 수정하고, 새 사진을 저장하거나 같은 옷을 추가한다. */
    @Transactional
    public Map<String, Object> updateClothes(long userId, long clothesId, ClothesUpdateRequest request,
            MultipartFile image) {
        ClothesClassification photoClassification = request.getPhotoClassification();
        if (photoClassification != null) {
            if (image == null || hasClothesInfo(request)) {
                throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "새 사진과 분류 결과를 함께 보내 주세요.", null);
            }
            try {
                clothesClassifier.checkAndAdjust(photoClassification);
            } catch (IllegalStateException exception) {
                throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "사진 분류 결과를 확인해 주세요.", exception);
            }
        }
        if (request.getPieces() != null && request.getTags() == null) {
            lockGroupRoot(userId, clothesId);
        }
        if (request.getTags() != null) {
            replaceTags(userId, clothesId, request.getTags());
        }
        updateClothesFields(userId, clothesId, request);
        if (image != null) {
            Path photo = savePhoto(userId, image);
            // DB 변경이 롤백되면 이번 요청에서 저장한 사진 파일도 정리한다.
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    if (status == STATUS_ROLLED_BACK) {
                        try {
                            Files.deleteIfExists(photo);
                        } catch (IOException exception) {
                            log.warn("저장에 실패한 옷 사진을 정리하지 못했습니다.", exception);
                        }
                    }
                }
            });
            String imageUrl = userId + "/" + photo.getFileName();
            if (clothesDao.updatePhoto(userId, clothesId, imageUrl) == 0) {
                throw new BusinessException(ErrorCode.CLOTHES_NOT_FOUND, null);
            }
            if (photoClassification != null) {
                // SQL이 직접 수정된 옷을 보호하며 AI 결과는 직접 수정으로 기록하지 않는다.
                saveClassification(userId, clothesId, imageUrl, photoClassification);
            }
        }
        if (request.getPieces() != null) {
            copyClothes(userId, clothesId, request.getPieces());
        }
        return findDetail(userId, clothesId);
    }

    /** 요청에 기본 옷 정보가 하나라도 포함됐는지 확인한다. */
    private boolean hasClothesInfo(ClothesUpdateRequest request) {
        return request.getName() != null || request.getCategory() != null || request.getSubType() != null
                || request.getMaterial() != null || request.getClo() != null || request.getBreathability() != null
                || request.getNeckCover() != null;
    }

    /** 옷 정보가 있으면 입력값을 검증해 저장하고, 보관 정보만 왔으면 해당 항목만 갱신한다. */
    private void updateClothesFields(long userId, long clothesId, ClothesUpdateRequest request) {
        if (!hasClothesInfo(request)) {
            if (request.isLocationSpecified() || request.getStorageStatus() != null) {
                updateClothesStorage(userId, clothesId, request.isLocationSpecified(),
                        request.getStorageLocationId(), request.getStorageStatus());
            }
            return;
        }
        String name = request.getName() == null ? "" : request.getName().strip();
        String subType = request.getSubType() == null ? "" : request.getSubType().strip();
        ClothesCategory category = request.getCategory();
        if (name.isEmpty() || name.length() > 50 || subType.isEmpty() || subType.length() > 30
                || category == null || request.getMaterial() == null) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "옷 이름, 분류, 종류와 소재를 확인해 주세요.", null);
        }
        boolean wearable = category != ClothesCategory.CARRY_ITEM;
        if (wearable && (request.getClo() == null || request.getClo().signum() < 0
                || request.getClo().compareTo(new BigDecimal("9.99")) > 0
                || request.getBreathability() == null || request.getBreathability() < 1
                || request.getBreathability() > 3)) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "보온력과 통풍을 확인해 주세요.", null);
        }
        if (request.isLocationSpecified()) {
            validateStorageLocation(userId, request.getStorageLocationId());
        }

        Clothes changes = new Clothes();
        changes.setUserId(userId);
        changes.setClothesId(clothesId);
        changes.setName(name);
        changes.setCategory(category);
        changes.setSubType(subType);
        changes.setMaterial(request.getMaterial());
        changes.setClo(wearable ? request.getClo() : null);
        changes.setBreathability(wearable ? request.getBreathability() : null);
        changes.setNeckCover(category == ClothesCategory.TOP && Boolean.TRUE.equals(request.getNeckCover()));
        changes.setStorageLocationId(request.getStorageLocationId());
        changes.setStorageStatus(request.getStorageStatus());
        if (clothesDao.update(changes, request.isLocationSpecified()) == 0) {
            throw new BusinessException(ErrorCode.CLOTHES_NOT_FOUND, null);
        }
    }

    /** 같은 옷 묶음이 공유하는 상황 태그를 중복 없이 교체한다. 빈 목록을 보내면 태그를 모두 지운다. */
    @Transactional
    public List<OccasionTag> replaceTags(long userId, long clothesId, List<OccasionTag> tags) {
        if (tags == null || tags.stream().anyMatch(Objects::isNull)) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "상황 태그 목록을 확인해 주세요.", null);
        }
        long tagOwner = lockGroupRoot(userId, clothesId);
        EnumSet<OccasionTag> uniqueTags = EnumSet.noneOf(OccasionTag.class);
        uniqueTags.addAll(tags);
        List<OccasionTag> savedTags = List.copyOf(uniqueTags);
        clothesDao.deleteTags(tagOwner);
        if (!savedTags.isEmpty()) {
            clothesDao.insertTags(tagOwner, savedTags);
        }
        return savedTags;
    }

    /** 위치 키가 들어오면 null도 반영하고, 상태 키에 명시된 null은 거부한다. */
    public void prepareStorageUpdate(StorageUpdateRequest request, boolean locationSpecified, boolean statusSpecified) {
        if (statusSpecified && request.getStorageStatus() == null) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "보관 상태는 비워 둘 수 없습니다.", null);
        }
        request.setLocationSpecified(locationSpecified);
    }

    /** 요청에 포함된 보관 항목만 변경하고 수정된 옷 정보를 반환한다. */
    @Transactional
    public Map<String, Object> updateClothesStorage(long userId, long clothesId, boolean locationSpecified,
            Long storageLocationId, StorageStatus storageStatus) {
        if (!locationSpecified && storageStatus == null) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "변경할 보관 위치나 상태를 보내 주세요.", null);
        }
        if (locationSpecified) {
            validateStorageLocation(userId, storageLocationId);
        }
        Clothes changes = new Clothes();
        changes.setUserId(userId);
        changes.setClothesId(clothesId);
        changes.setStorageLocationId(storageLocationId);
        changes.setStorageStatus(storageStatus);
        int updated = clothesDao.updateStorage(changes, locationSpecified);
        if (updated == 0) {
            throw new BusinessException(ErrorCode.CLOTHES_NOT_FOUND, null);
        }
        return findDetail(userId, clothesId);
    }

    /** 같은 그룹에 옷 한 벌을 추가하고 새 옷 ID를 반환한다. 사진 파일은 공유한다. */
    @Transactional
    public Long copyClothes(long userId, long clothesId) {
        lockGroupRoot(userId, clothesId);
        Clothes clothes = findOwnedClothes(userId, clothesId);
        if (clothes.getSameGroupId() == null) {
            clothes.setSameGroupId(clothes.getClothesId());
        }
        if (findStorageLocation(userId, clothes.getStorageLocationId()) == null) {
            clothes.setStorageLocationId(null);
        }
        // 기존 등록 쿼리가 새 옷 ID를 발급하고 원본 사진 경로와 그룹 ID를 그대로 저장한다.
        clothesDao.insert(clothes);
        return clothes.getClothesId();
    }

    /** 요청한 보관 위치마다 한 벌씩 원본 그룹에 추가한다. */
    @Transactional
    public Long copyClothes(long userId, long clothesId, List<ClothesPieceCreateRequest> pieces) {
        if (pieces == null || pieces.isEmpty()) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "추가할 옷의 보관 위치 목록을 보내 주세요.", null);
        }
        lockGroupRoot(userId, clothesId);
        Clothes clothes = findOwnedClothes(userId, clothesId);
        if (clothes.getSameGroupId() == null) {
            clothes.setSameGroupId(clothes.getClothesId());
        }
        validatePieceLocations(userId, pieces);
        clothesDao.insertBatch(clothes, pieces);
        return clothes.getClothesId();
    }

    /** 상세·복사·재분류에 사용할 사용자 소유의 삭제되지 않은 옷을 조회한다. */
    private Clothes findOwnedClothes(long userId, long clothesId) {
        Clothes clothes = clothesDao.findByUserIdAndClothesId(userId, clothesId);
        if (clothes == null) {
            throw new BusinessException(ErrorCode.CLOTHES_NOT_FOUND, null);
        }
        return clothes;
    }

    /** 묶음의 대표 행을 잠가 같은 묶음의 변경 요청이 동시에 처리되지 않게 한다. */
    private long lockGroupRoot(long userId, long clothesId) {
        Long rootId = clothesDao.lockGroupRoot(userId, clothesId);
        if (rootId == null) {
            throw new BusinessException(ErrorCode.CLOTHES_NOT_FOUND, null);
        }
        return rootId;
    }

    /** 지정된 보관 위치가 이 사용자의 활성 위치인 경우에만 반환한다. */
    private StorageLocation findStorageLocation(long userId, Long storageLocationId) {
        if (storageLocationId == null) {
            return null;
        }
        return storageDao.findById(userId, storageLocationId);
    }

    /** 등록 전 미리보기용으로 첨부 사진을 AI에 보내고, 결과만 반환한다. */
    public ClothesClassification classifyClothes(MultipartFile image) {
        MediaType contentType = MediaType.parseMediaType(validatePhoto(image));
        try {
            return clothesClassifier.classify(contentType, image.getBytes());
        } catch (IOException exception) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "옷 사진을 읽을 수 없습니다.", exception);
        }
    }

    /** 등록된 옷의 저장 사진을 다시 분류하고 해당 옷의 분류값을 갱신한다. */
    public ClothesClassification reclassifyClothes(long userId, long clothesId) {
        return reclassifyClothes(userId, clothesId, null);
    }

    /** 첨부한 사진이나 서버에 저장된 사진으로 옷을 다시 분류한다. */
    public ClothesClassification reclassifyClothes(long userId, long clothesId, MultipartFile image) {
        Clothes clothes = findOwnedClothes(userId, clothesId);
        // 사용자가 직접 고친 분류값을 보호한다.
        if (clothes.isUserEdited()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "직접 수정한 옷은 다시 분류할 수 없습니다.");
        }

        String imageUrl = clothes.getImageUrl();
        ClothesClassification result;
        if (image != null) {
            result = classifyClothes(image);
        } else {
            if (browserPhotoKey(imageUrl) != null) {
                throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "브라우저에 저장된 옷 사진을 첨부해 주세요.", null);
            }
            ClothesPhotoResponse photo = readPhoto(userId, imageUrl);
            result = clothesClassifier.classify(photo.getContentType(), photo.getBytes());
        }
        // AI 호출 중 사진 경로가 바뀌거나, 옷이 삭제 또는 직접 수정되면 갱신하지 않는다.
        if (saveClassification(userId, clothesId, imageUrl, result) == 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "분류 도중 옷 정보가 변경되었습니다.");
        }
        return result;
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
        clothes.setBreathability(result.getBreathability());
        return clothesDao.updateClassification(clothes);
    }

    /** 소유권을 확인한 후 옷 사진을 읽어 반환한다. */
    public ClothesPhotoResponse getPhoto(long userId, long clothesId) {
        return readPhoto(userId, findOwnedClothes(userId, clothesId).getImageUrl());
    }

    /** 사용자 폴더와 허용된 파일 이름을 확인한 뒤 사진 경로를 만든다. */
    private Path storedPhotoPath(long userId, String imageUrl) {
        String prefix = userId + "/";
        if (imageUrl == null || !imageUrl.startsWith(prefix)) {
            return null;
        }
        String filename = imageUrl.substring(prefix.length());
        return PHOTO_FILENAME.matcher(filename).matches() ? photoDirectory(userId).resolve(filename) : null;
    }

    /** 소유권 확인을 마친 옷의 저장 경로에서 사진 파일을 읽는다. */
    private ClothesPhotoResponse readPhoto(long userId, String imageUrl) {
        Path photo = storedPhotoPath(userId, imageUrl);
        if (photo == null || Files.isSymbolicLink(photo.getParent())
                || !Files.isRegularFile(photo, LinkOption.NOFOLLOW_LINKS)) {
            throw new BusinessException(ErrorCode.CLOTHES_NOT_FOUND, "옷 사진을 찾을 수 없습니다.", null);
        }
        // 확장자로 응답 형식을 정하고 파일 내용을 바이트 배열로 읽는다.
        try {
            // 파일 이름의 확장자로 응답에 넣을 이미지 형식을 찾는다. 예를 들어 .png는 image/png다.
            MediaType contentType = MediaTypeFactory.getMediaType(photo.getFileName().toString())
                    // 형식을 찾지 못하면 일반 파일 데이터 형식을 사용한다.
                    .orElse(MediaType.APPLICATION_OCTET_STREAM);
            return new ClothesPhotoResponse(contentType, Files.readAllBytes(photo));
        } catch (NoSuchFileException exception) {
            // 파일을 읽으려는 시점에 사진이 없으면 404를 반환한다.
            throw new BusinessException(ErrorCode.CLOTHES_NOT_FOUND, "옷 사진을 찾을 수 없습니다.", exception);
        } catch (IOException exception) {
            // 그 외의 파일 읽기 오류는 서버 오류인 500으로 응답한다.
            throw new BusinessException(ErrorCode.CLOTHES_LOAD_FAILED, "옷 사진을 읽을 수 없습니다.", exception);
        }
    }

    /** 서버 실행 계정의 홈 디렉터리 아래에 있는 사용자별 사진 폴더 경로를 만든다. */
    private Path photoDirectory(long userId) {
        return Path.of(System.getProperty("user.home"), ".mailook", "clothes-photos", Long.toString(userId));
    }

    /** 같은 옷 여러 벌은 업로드한 사진 파일 하나를 공유한다. */
    public void createClothes(long userId, ClothesCreateRequest request, MultipartFile image) {
        // 분류값을 엔티티에 복사하고, 소유자 ID는 인증에서 전달받은 값으로 설정한다.
        Clothes clothes = new Clothes();
        clothes.setUserId(userId);
        clothes.setName(request.getName());
        clothes.setCategory(request.getCategory());
        clothes.setSubType(request.getSubType());
        clothes.setMaterial(request.getMaterial());
        clothes.setClo(request.getClo());
        clothes.setBreathability(request.getBreathability());
        clothes.setNeckCover(request.isNeckCover());
        clothes.setStorageLocationId(request.getStorageLocationId());
        clothes.setStorageStatus(request.getStorageStatus());
        clothes.setUserEdited(request.isUserEdited());

        List<ClothesPieceCreateRequest> pieces = request.getPieces();
        if (pieces == null) {
            validateStorageLocation(userId, clothes.getStorageLocationId());
        } else {
            if (pieces.size() < 2) {
                throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "등록할 옷을 두 벌 이상 입력해 주세요.", null);
            }
            validatePieceLocations(userId, pieces);
        }
        Path photo = savePhoto(userId, image);
        clothes.setImageUrl(userId + "/" + photo.getFileName());
        try {
            if (pieces == null) {
                clothesDao.insert(clothes);
            } else {
                clothesDao.insertBatch(clothes, pieces);
            }
        } catch (RuntimeException exception) {
            try {
                Files.deleteIfExists(photo);
            } catch (IOException cleanupError) {
                exception.addSuppressed(cleanupError);
            }
            throw exception;
        }
    }

    /** 업로드한 사진을 검증하고 사용자별 폴더에 저장한다. */
    private Path savePhoto(long userId, MultipartFile image) {
        String contentType = validatePhoto(image);
        String extension = contentType.equals("image/jpeg") ? "jpg" : contentType.substring("image/".length());
        Path directory = photoDirectory(userId);
        Path photo = directory.resolve("photo-" + UUID.randomUUID() + "." + extension);
        try {
            Files.createDirectories(directory);
            if (Files.isSymbolicLink(directory)) {
                throw new IOException("Invalid clothes photo directory");
            }
            try (var input = image.getInputStream()) {
                Files.copy(input, photo);
            }
            return photo;
        } catch (IOException exception) {
            try {
                Files.deleteIfExists(photo);
            } catch (IOException cleanupError) {
                exception.addSuppressed(cleanupError);
            }
            throw new BusinessException(ErrorCode.CLOTHES_CREATE_FAILED, exception);
        }
    }

    /** 파일의 앞부분을 확인해 허용된 이미지의 MIME 타입을 반환한다. */
    private String validatePhoto(MultipartFile image) {
        // 업로드한 사진이 비어 있는지 먼저 확인한다.
        if (image == null || image.isEmpty()) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "옷 사진을 첨부해 주세요.", null);
        }

        // 파일의 첫 바이트를 읽어 실제 이미지 형식을 확인한다.
        String contentType;
        try (var input = new BufferedInputStream(image.getInputStream())) {
            contentType = URLConnection.guessContentTypeFromStream(input);
            // 일부 JPEG는 표준 감지기가 인식하지 못하므로 JPEG 시작 바이트도 확인한다.
            if (contentType == null && input.read() == 0xFF && input.read() == 0xD8 && input.read() == 0xFF) {
                contentType = "image/jpeg";
            }
        } catch (IOException exception) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "옷 사진을 읽을 수 없습니다.", exception);
        }
        if (!"image/jpeg".equals(contentType) && !"image/png".equals(contentType)
                && !"image/gif".equals(contentType)) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "JPG, PNG, GIF 사진을 첨부해 주세요.", null);
        }
        return contentType;
    }


    /** 여러 벌을 등록할 때 각 벌의 보관 위치를 확인한다. */
    private void validatePieceLocations(long userId, List<ClothesPieceCreateRequest> pieces) {
        for (ClothesPieceCreateRequest piece : pieces) {
            if (piece == null) {
                throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "보관 위치를 확인해 주세요.", null);
            }
            validateStorageLocation(userId, piece.getStorageLocationId());
        }
    }

    /** 위치가 지정된 경우에만 해당 사용자의 삭제되지 않은 위치인지 확인한다. */
    private void validateStorageLocation(long userId, Long locationId) {
        if (locationId != null && storageDao.findById(userId, locationId) == null) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "보관 위치를 확인해 주세요.", null);
        }
    }

    /** 같은 옷 묶음을 잠근 뒤 해당 묶음의 옷을 논리 삭제한다. */
    @Transactional
    public void deleteClothes(long userId, long clothesId) {
        lockGroupRoot(userId, clothesId);
        if (clothesDao.delete(userId, clothesId) == 0) {
            throw new BusinessException(ErrorCode.CLOTHES_NOT_FOUND, null);
        }
    }
}
