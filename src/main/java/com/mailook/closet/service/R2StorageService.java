package com.mailook.closet.service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.MediaTypeFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import com.mailook.closet.dto.ClothesPhotoResponse;
import com.mailook.global.exception.BusinessException;
import com.mailook.global.exception.ErrorCode;

import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.*;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;

@Service
public class R2StorageService {
    private final S3Client r2Client;
    private final S3Presigner r2Presigner;
    private final String bucket;

    public R2StorageService(S3Client r2Client, S3Presigner r2Presigner,
            @Value("${r2.bucket}") String bucket) {
        this.r2Client = r2Client;
        this.r2Presigner = r2Presigner;
        this.bucket = bucket;
    }

    // 2026-12-04 변경 후: 고유 폴더에 원본 파일명으로 저장한다. contentType은 ClothesService에서 검증한다.
    public String upload(long userId, MultipartFile file, String contentType) {
        // 업로드 요청에서 원본 파일명을 가져온다. 이름이 없으면 아래 검사에서 걸러진다.
        String originalFilename = file.getOriginalFilename();
        String filename = originalFilename == null ? "" : originalFilename.replace('\\', '/');
        // 폴더 경로가 함께 넘어와도 마지막 부분인 파일 이름만 사용한다.
        filename = filename.substring(filename.lastIndexOf('/') + 1);
        // 사진마다 고유 폴더를 만들어 같은 이름의 파일도 덮어쓰지 않게 한다.
        String key = "clothes/" + userId + "/" + UUID.randomUUID() + "/" + filename;
        // 빈 이름, 경로를 뜻하는 이름(.과 ..), 줄바꿈 같은 제어 문자를 거른다.
        // R2 객체 키로 사용할 전체 경로가 DB의 500자 제한과 R2의 1,024바이트 제한에 맞는지도 확인한다.
        if (filename.isBlank() || filename.equals(".") || filename.equals("..")
                || filename.codePoints().anyMatch(Character::isISOControl)
                || key.codePointCount(0, key.length()) > 500
                || key.getBytes(StandardCharsets.UTF_8).length > 1024) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "사진 파일 이름을 확인해 주세요.", null);
        }
        try {
            // 사진의 실제 데이터와 이미지 형식(JPG, PNG, GIF)을 R2 버킷에 저장한다.
            r2Client.putObject(PutObjectRequest.builder().bucket(bucket).key(key)
                    .contentType(contentType).build(), RequestBody.fromBytes(file.getBytes()));
            // 나중에 사진을 다시 찾을 수 있도록 R2 객체 키를 반환한다.
            return key;
        } catch (IOException | SdkException exception) {
            // 파일을 읽거나 R2에 저장하는 과정에서 생긴 오류를 옷 등록 실패로 전달한다.
            throw new BusinessException(ErrorCode.CLOTHES_CREATE_FAILED, exception);
        }
    }

    public String generatePresignedUrl(String key) {
        GetObjectRequest request = GetObjectRequest.builder().bucket(bucket).key(key).build();
        return r2Presigner.presignGetObject(GetObjectPresignRequest.builder()
                .signatureDuration(Duration.ofHours(1)).getObjectRequest(request).build())
                .url().toString();
    }

    public ClothesPhotoResponse read(String key) {
        try {
            var result = r2Client.getObjectAsBytes(GetObjectRequest.builder()
                    .bucket(bucket).key(key).build());
            String storedContentType = result.response().contentType();
            MediaType contentType = switch (storedContentType == null ? "" : storedContentType) {
                case "image/jpeg" -> MediaType.IMAGE_JPEG;
                case "image/png" -> MediaType.IMAGE_PNG;
                case "image/gif" -> MediaType.IMAGE_GIF;
                default -> MediaTypeFactory.getMediaType(key)
                        .orElse(MediaType.APPLICATION_OCTET_STREAM);
            };
            return new ClothesPhotoResponse(contentType, result.asByteArray());
        } catch (S3Exception exception) {
            if (exception.statusCode() == 404) {
                throw new BusinessException(ErrorCode.CLOTHES_NOT_FOUND, "옷 사진을 찾을 수 없습니다.", exception);
            }
            throw new BusinessException(ErrorCode.CLOTHES_LOAD_FAILED, "옷 사진을 읽을 수 없습니다.", exception);
        } catch (SdkException exception) {
            throw new BusinessException(ErrorCode.CLOTHES_LOAD_FAILED, "옷 사진을 읽을 수 없습니다.", exception);
        }
    }

    public void delete(String key) {
        r2Client.deleteObject(DeleteObjectRequest.builder().bucket(bucket).key(key).build());
    }
}

// 2026-12-04 변경 전
//     public String upload(long userId, MultipartFile file, String contentType) {
//         String extension = switch (contentType) {
//             case "image/jpeg" -> "jpg";
//             case "image/png" -> "png";
//             case "image/gif" -> "gif";
//             default -> throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE,
//                     "JPG, PNG, GIF 사진을 첨부해 주세요.", null);
//         };
//         String key = "clothes/" + userId + "/photo-" + UUID.randomUUID() + "." + extension;
//
//     // read: determine the media type from the object key.
//             MediaType contentType = MediaTypeFactory.getMediaType(key)
//                     .orElse(MediaType.APPLICATION_OCTET_STREAM);
// 2026-12-04 변경 전 끝
