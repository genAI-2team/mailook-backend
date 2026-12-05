package com.mailook.closet.service;

import java.time.Duration;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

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
    private final String publicBaseUrl;

    public R2StorageService(S3Client r2Client, S3Presigner r2Presigner,
            @Value("${r2.bucket}") String bucket,
            @Value("${r2.public.url}") String publicBaseUrl) {
        this.r2Client = r2Client;
        this.r2Presigner = r2Presigner;
        this.bucket = bucket;
        // 값이 /로 끝나면 //clothes/... 가 되므로 끝 슬래시를 뺀다.
        this.publicBaseUrl = publicBaseUrl.replaceAll("/+$", "");
    }

    // 옷장에 올리는 파일은 WebP로 변환한다. 키는 clothes/{userId}/{UUID}.webp이고, 이름이 매번 달라 같은 이름 검사는 하지 않는다.
    public String upload(long userId, byte[] webp) {
        String key = "clothes/" + userId + "/" + UUID.randomUUID() + ".webp";
        try {
            r2Client.putObject(PutObjectRequest.builder().bucket(bucket).key(key)
                    .contentType("image/webp").build(), RequestBody.fromBytes(webp));
            return key;
        } catch (SdkException exception) {
            throw new BusinessException(ErrorCode.CLOTHES_CREATE_FAILED, exception);
        }
    }

    // 화면에 넣을 공개 주소. DB에는 객체 키만 둔다.
    public String publicUrl(String key) {
        return publicBaseUrl + "/" + key;
    }

    public String generatePresignedUrl(String key) {
        GetObjectRequest request = GetObjectRequest.builder().bucket(bucket).key(key).build();
        return r2Presigner.presignGetObject(GetObjectPresignRequest.builder()
                .signatureDuration(Duration.ofHours(1)).getObjectRequest(request).build())
                .url().toString();
    }

    public void delete(String key) {
        r2Client.deleteObject(DeleteObjectRequest.builder().bucket(bucket).key(key).build());
    }
}
