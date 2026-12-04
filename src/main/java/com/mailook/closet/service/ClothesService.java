package com.mailook.closet.service;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.net.URLConnection;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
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
import com.mailook.closet.dto.ClothesPhotoResponse;
import com.mailook.closet.entity.Clothes;
import com.mailook.closet.enums.ClothesCategory;
import com.mailook.closet.enums.OccasionTag;
import com.mailook.closet.enums.StorageStatus;
import com.mailook.global.exception.BusinessException;
import com.mailook.global.exception.ErrorCode;

/** 사용자별 옷 목록과 사진을 조회하고, 새 옷을 사진 및 보관 위치와 함께 등록한다. */
@Service
public class ClothesService {
    private static final Logger log = LoggerFactory.getLogger(ClothesService.class);
    private static final String TEMP_PHOTO_URL = "/images/login-outfit.png";
    private static final String UUID_PATTERN = "[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}";
    private static final Pattern PHOTO_KEY_SUFFIX = Pattern.compile(
            "photo-(?:[0-9]+|" + UUID_PATTERN + ")\\.(?:jpg|png|gif)"
            + "|" + UUID_PATTERN + "/(?!\\.{1,2}$)[^/\\\\\\p{Cc}]+");

    private final ClothesDao clothesDao; // 옷과 사진 저장 경로를 조회하고 등록한다.
    private final StorageLocationDao storageDao; // 보관 위치가 사용자 소유인지 확인한다.

    private final ClothesClassifier clothesClassifier;

    private final R2StorageService r2StorageService;

    public ClothesService(
            ClothesDao clothesDao,
            StorageLocationDao storageDao,
            ClothesClassifier clothesClassifier,
            R2StorageService r2StorageService) {

        this.clothesDao = clothesDao;
        this.storageDao = storageDao;
        this.clothesClassifier = clothesClassifier;

        this.r2StorageService = r2StorageService;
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

    /** 2026-12-04 변경 후: 저장된 R2 객체 키를 인증이 필요한 사진 API 주소로 바꾼다. */
    public String displayPhotoUrl(Clothes clothes) {
        String key = clothes.getImageUrl();
        if (key == null || key.isBlank()) {
            return null;
        }
        return isOwnedPhotoKey(clothes.getUserId(), key)
                ? "/api/clothes/" + clothes.getClothesId() + "/photo" : TEMP_PHOTO_URL;
    }

    private boolean isOwnedPhotoKey(long userId, String key) {
        String prefix = "clothes/" + userId + "/";
        return key != null && key.startsWith(prefix)
                && PHOTO_KEY_SUFFIX.matcher(key.substring(prefix.length())).matches();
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
            ClothesClassification photoClassification, MultipartFile image) {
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
        // 태그, 벌 추가, 사진만 보낸 요청은 보관 위치를 바꾸지 않는다.
        if (!hasClothesInfo) {
            if (changes.getStorageLocationId() != null || changes.getStorageStatus() != null) {
                changes.setUserId(userId);
                changes.setClothesId(clothesId);
                updateClothesStorage(changes);
            }
        } else {
            changes.setUserId(userId);
            changes.setClothesId(clothesId);
            validateStorageLocation(userId, changes.getStorageLocationId());
            if (clothesDao.update(changes) == 0) {
                throw new BusinessException(ErrorCode.CLOTHES_NOT_FOUND, null);
            }
        }
        if (image != null) {
            String key = uploadPhoto(userId, image);
            if (clothesDao.updatePhoto(userId, clothesId, key) == 0) {
                throw new BusinessException(ErrorCode.CLOTHES_NOT_FOUND, null);
            }
            if (photoClassification != null) {
                saveClassification(userId, clothesId, key, photoClassification);
            }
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

    /** 요청에 포함된 보관 항목만 변경하고 수정된 옷 정보를 반환한다. */
    @Transactional
    public Clothes updateClothesStorage(Clothes changes) {
        validateStorageLocation(changes.getUserId(), changes.getStorageLocationId());
        int updated = clothesDao.updateStorage(changes);
        if (updated == 0) {
            throw new BusinessException(ErrorCode.CLOTHES_NOT_FOUND, null);
        }
        return findOwned(changes.getUserId(), changes.getClothesId());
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
            return clothesClassifier.classify(contentType, image.getBytes());
        } catch (IOException exception) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "옷 사진을 읽을 수 없습니다.", exception);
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
        clothes.setBreathability(result.getBreathability());
        return clothesDao.updateClassification(clothes);
    }

    /** 소유권을 확인한 후 옷 사진을 읽어 반환한다. */
    public ClothesPhotoResponse getPhoto(long userId, long clothesId) {
        String key = findOwned(userId, clothesId).getImageUrl();
        if (!isOwnedPhotoKey(userId, key)) {
            throw new BusinessException(ErrorCode.CLOTHES_NOT_FOUND, "옷 사진을 찾을 수 없습니다.", null);
        }
        return r2StorageService.read(key);
    }

    /** 같은 옷 여러 벌은 업로드한 사진 파일 하나를 공유한다. */
    @Transactional
    public void createClothes(long userId, Clothes clothes, List<Long> pieceLocations, MultipartFile image) {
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
        if (pieceLocations == null) {
            clothesDao.insert(clothes);
        } else {
            insertPieces(clothes, pieceLocations);
        }
    }

    /** 2026-12-04 변경 후: 등록·교체 사진을 R2에 올리고, DB 롤백 시 새 객체를 정리한다. */
    private String uploadPhoto(long userId, MultipartFile image) {
        // 사진 형식을 확인한 뒤 R2에 올린다. key는 R2에서 이 사진을 찾을 때 쓰는 저장 경로다.
        String key = r2StorageService.upload(userId, image, validatePhoto(image));
        // DB 저장 작업이 진행 중이면, 그 작업이 끝난 뒤 실행할 정리 코드를 등록한다.
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    // DB 변경이 취소(롤백)되어도 R2에 올린 사진은 남으므로 직접 지운다.
                    if (status == STATUS_ROLLED_BACK) {
                        try {
                            r2StorageService.delete(key);
                        } catch (RuntimeException exception) {
                            // 삭제 오류는 서버 로그에 남겨 나중에 어떤 사진인지 확인할 수 있게 한다.
                            log.warn("Failed to clean up R2 photo {} after rollback", key, exception);
                        }
                    }
                }
            });
        }
        // 호출한 곳에서 이 경로를 옷의 사진 정보로 DB에 저장한다.
        return key;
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

    /** 같은 옷 묶음의 옷을 논리 삭제한다. */
    @Transactional
    public void deleteClothes(long userId, long clothesId) {
        if (clothesDao.delete(userId, clothesId) == 0) {
            throw new BusinessException(ErrorCode.CLOTHES_NOT_FOUND, null);
        }
    }
}

// 2026-12-04 변경 전
//
// [-6,4 +5,0]
// import java.nio.file.Files;
// import java.nio.file.LinkOption;
// import java.nio.file.NoSuchFileException;
// import java.nio.file.Path;
//
// [-13 +8,0]
// import java.util.UUID;
//
// [-17 +13,0]
// import org.springframework.http.MediaTypeFactory;
//
// [-37 +35]
//     // 클라우드 주소를 내려주기 전까지 프런트의 public 폴더에 있는 이미지를 사용한다.
//
// [-39,3 +37,4]
//     private static final String LOCAL_PHOTO_PREFIX = "local-storage:";
//     private static final Pattern PHOTO_FILENAME = Pattern.compile(
//             "photo-(?:[0-9]+|[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12})\\.(jpg|png|gif)");
//
// [-48,2 +47,8]
//     public ClothesService(ClothesDao clothesDao, StorageLocationDao storageDao,
//             ClothesClassifier clothesClassifier) {
//
// [-53 +57,0]
//     }
//
// [-67 +73]
//     /** 저장된 사진 경로를 화면용 주소로 바꾼다. 클라우드 연결 시 이곳에서 표시할 URL을 만든다. */
//
// [-69,2 +75,2]
//         String storedImagePath = clothes.getImageUrl();
//         if (storedImagePath == null || storedImagePath.isBlank()) {
//
// [-73,5 +79,2]
//         if (browserPhotoKey(storedImagePath) != null) {
//             return storedImagePath;
//         }
//         return storedPhotoPath(clothes.getUserId(), storedImagePath) == null
//                 ? TEMP_PHOTO_URL : "/api/clothes/" + clothes.getClothesId() + "/photo";
//
// [-80,4 +83,4]
//     /** 브라우저에 저장된 사진 주소에서 저장 키를 추출한다. */
//     private String browserPhotoKey(String imageUrl) {
//         return imageUrl != null && imageUrl.startsWith(LOCAL_PHOTO_PREFIX)
//                 ? imageUrl.substring(LOCAL_PHOTO_PREFIX.length()) : null;
//
// [-123,14 +126,4]
//         Path photo = image == null ? null : savePhoto(userId, image);
//         try {
//             if (photo != null) {
//                 String imageUrl = userId + "/" + photo.getFileName();
//                 if (clothesDao.updatePhoto(userId, clothesId, imageUrl) == 0) {
//                     throw new BusinessException(ErrorCode.CLOTHES_NOT_FOUND, null);
//                 }
//                 if (photoClassification != null) {
//                     // SQL이 직접 수정된 옷을 보호하며 AI 결과는 직접 수정으로 기록하지 않는다.
//                     saveClassification(userId, clothesId, imageUrl, photoClassification);
//                 }
//             }
//             if (pieceLocations != null) {
//                 copyClothes(userId, clothesId, pieceLocations);
//
// [-138,8 +131,2]
//             return findOwned(userId, clothesId);
//         } catch (RuntimeException exception) {
//             if (photo != null) {
//                 try {
//                     Files.deleteIfExists(photo);
//                 } catch (IOException cleanupError) {
//                     exception.addSuppressed(cleanupError);
//                 }
//
// [-147 +133,0]
//             throw exception;
//
// [-236,18 +226,2]
//         return readPhoto(userId, findOwned(userId, clothesId).getImageUrl());
//     }
//
//     /** 사용자 폴더와 허용된 파일 이름을 확인한 뒤 사진 경로를 만든다. */
//     private Path storedPhotoPath(long userId, String imageUrl) {
//         String prefix = userId + "/";
//         if (imageUrl == null || !imageUrl.startsWith(prefix)) {
//             return null;
//         }
//         String filename = imageUrl.substring(prefix.length());
//         return PHOTO_FILENAME.matcher(filename).matches() ? photoDirectory(userId).resolve(filename) : null;
//     }
//
//     /** 소유권 확인을 마친 옷의 저장 경로에서 사진 파일을 읽는다. */
//     private ClothesPhotoResponse readPhoto(long userId, String imageUrl) {
//         Path photo = storedPhotoPath(userId, imageUrl);
//         if (photo == null || Files.isSymbolicLink(photo.getParent())
//                 || !Files.isRegularFile(photo, LinkOption.NOFOLLOW_LINKS)) {
//
// [-256,19 +230]
//         // 확장자로 응답 형식을 정하고 파일 내용을 바이트 배열로 읽는다.
//         try {
//             // 파일 이름의 확장자로 응답에 넣을 이미지 형식을 찾는다. 예를 들어 .png는 image/png다.
//             MediaType contentType = MediaTypeFactory.getMediaType(photo.getFileName().toString())
//                     // 형식을 찾지 못하면 일반 파일 데이터 형식을 사용한다.
//                     .orElse(MediaType.APPLICATION_OCTET_STREAM);
//             return new ClothesPhotoResponse(contentType, Files.readAllBytes(photo));
//         } catch (NoSuchFileException exception) {
//             // 파일을 읽으려는 시점에 사진이 없으면 404를 반환한다.
//             throw new BusinessException(ErrorCode.CLOTHES_NOT_FOUND, "옷 사진을 찾을 수 없습니다.", exception);
//         } catch (IOException exception) {
//             // 그 외의 파일 읽기 오류는 서버 오류인 500으로 응답한다.
//             throw new BusinessException(ErrorCode.CLOTHES_LOAD_FAILED, "옷 사진을 읽을 수 없습니다.", exception);
//         }
//     }
//
//     /** 서버 실행 계정의 홈 디렉터리 아래에 있는 사용자별 사진 폴더 경로를 만든다. */
//     private Path photoDirectory(long userId) {
//         return Path.of(System.getProperty("user.home"), ".mailook", "clothes-photos", Long.toString(userId));
//
// [-291,15 +247,5]
//         Path photo = savePhoto(userId, image);
//         clothes.setImageUrl(userId + "/" + photo.getFileName());
//         try {
//             if (pieceLocations == null) {
//                 clothesDao.insert(clothes);
//             } else {
//                 insertPieces(clothes, pieceLocations);
//             }
//         } catch (RuntimeException exception) {
//             try {
//                 Files.deleteIfExists(photo);
//             } catch (IOException cleanupError) {
//                 exception.addSuppressed(cleanupError);
//             }
//             throw exception;
//
// [-309,22 +255,16]
//     /** 업로드한 사진을 검증하고 사용자별 폴더에 저장한다. */
//     private Path savePhoto(long userId, MultipartFile image) {
//         String contentType = validatePhoto(image);
//         String extension = contentType.equals("image/jpeg") ? "jpg" : contentType.substring("image/".length());
//         Path directory = photoDirectory(userId);
//         Path photo = directory.resolve("photo-" + UUID.randomUUID() + "." + extension);
//         try {
//             Files.createDirectories(directory);
//             if (Files.isSymbolicLink(directory)) {
//                 throw new IOException("Invalid clothes photo directory");
//             }
//             try (var input = image.getInputStream()) {
//                 Files.copy(input, photo);
//             }
//             return photo;
//         } catch (IOException exception) {
//             try {
//                 Files.deleteIfExists(photo);
//             } catch (IOException cleanupError) {
//                 exception.addSuppressed(cleanupError);
//             }
//             throw new BusinessException(ErrorCode.CLOTHES_CREATE_FAILED, exception);
// 2026-12-04 변경 전 끝
