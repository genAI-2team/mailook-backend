// 2026-12-05 추가 - 전신 사진을 검증하고 사용자 소유의 옷 사진으로 착용 이미지 생성을 요청합니다.
package com.mailook.closet.service;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URLConnection;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;

import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;

import com.mailook.ai.tryon.TryOnImageGenerator;
import com.mailook.ai.tryon.TryOnPhotoChecker;
import com.mailook.ai.tryon.dto.TryOnPhotoCheck;
import com.mailook.closet.dto.ReferencePhoto;
import com.mailook.global.exception.BusinessException;
import com.mailook.global.exception.ErrorCode;

@Service
public class BodyPhotoService {
    private final ClothesService clothes;
    private final TryOnImageGenerator generator;
    private final TryOnPhotoChecker checker;

    public BodyPhotoService(ClothesService clothes, TryOnImageGenerator generator, TryOnPhotoChecker checker) {
        this.clothes = clothes;
        this.generator = generator;
        this.checker = checker;
    }

    // 이미지 생성에 필요한 전신 사진과 옷 사진을 순서대로 모읍니다.
    public List<ReferencePhoto> loadReferences(long userId, byte[] image, List<Long> clothesIds) {
        // 옷 ID 목록에는 1~10개가 들어 있어야 합니다.
        if (clothesIds == null || clothesIds.isEmpty() || clothesIds.size() > 10) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "입힐 옷을 선택해 주세요.", null);
        }

        // ID를 하나씩 확인합니다. 비어 있거나 0 이하인 ID는 사용할 수 없습니다.
        for (Long clothesId : clothesIds) {
            if (clothesId == null || clothesId <= 0) {
                throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "입힐 옷을 선택해 주세요.", null);
            }
        }
        // OpenAI가 첫 번째 사진을 사람 사진으로 사용하므로 전신 사진을 맨 앞에 넣습니다.
        List<ReferencePhoto> photos = new ArrayList<>();
        photos.add(validatePhoto(image));
        // distinct()는 같은 옷 ID가 여러 번 들어와도 처음 한 번만 남깁니다.
        for (long clothesId : clothesIds.stream().distinct().toList()) {
            // 로그인 사용자가 소유한 옷인지 확인한 뒤 R2에서 사진을 읽습니다.
            byte[] photo = clothes.readPhotoForTryOn(userId, clothesId);
            // 사진 내용에서 파일 형식을 확인해서 사진 데이터와 함께 담습니다.
            photos.add(new ReferencePhoto(getPhotoType(photo, true), photo));
        }
        return photos;
    }

    // [2026-12-11] 생성 전에 사진을 확인한다. 전신 사진이 사람이 아니거나 옷이 아닌 옷 사진이 있으면 생성하지 않는다.
    // 얼굴이 잘리거나 가려진 사진은 몸이 사람으로 보이면 통과한다.
    public void checkPhotos(List<ReferencePhoto> photos) {
        TryOnPhotoCheck check = checker.check(photos);
        if (!Boolean.TRUE.equals(check.getPerson())) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "사람이 보이는 전신 사진을 올려 주세요.", null);
        }
        // 1번(전신 사진)이나 범위 밖 번호는 무시한다.
        boolean notClothing = check.getNotClothing() != null && check.getNotClothing().stream()
                .anyMatch(number -> number != null && number >= 2 && number <= photos.size());
        if (notClothing) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE,
                    "옷이 아닌 사진으로 등록된 옷이 있어요. 옷장에서 사진을 바꿔 주세요.", null);
        }
    }

    // 준비한 사진을 이미지 생성기에 전달합니다. 중간 결과가 오면 onPartial로 순번을 알립니다.
    public byte[] generateRender(List<ReferencePhoto> photos, IntConsumer onPartial) throws IOException {
        return generator.generate(photos, onPartial);
    }

    // 전신 사진이 비어 있거나 10MB를 넘으면 이미지 생성을 요청하기 전에 거절합니다.
    private ReferencePhoto validatePhoto(byte[] image) {
        if (image == null || image.length == 0 || image.length > 10 * 1024 * 1024) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "10MB 이하의 전신 사진을 올려 주세요.", null);
        }
        // false를 전달해서 전신 사진에는 JPG, PNG, GIF만 허용합니다.
        return new ReferencePhoto(getPhotoType(image, false), image);
    }

    // 파일 이름 대신 실제 바이트를 읽어 이미지 형식(MediaType)을 확인합니다.
    private MediaType getPhotoType(byte[] image, boolean closetPhoto) {
        // 옷장 사진은 WebP일 수 있습니다. 앞 12바이트의 RIFF와 WEBP 표시를 확인합니다.
        if (closetPhoto && image.length >= 12
                && image[0] == 'R' && image[1] == 'I' && image[2] == 'F' && image[3] == 'F'
                && image[8] == 'W' && image[9] == 'E' && image[10] == 'B' && image[11] == 'P') {
            return MediaType.parseMediaType("image/webp");
        }
        // byte[]를 읽을 수 있는 스트림으로 감쌉니다. try 블록을 벗어나면 자동으로 닫힙니다.
        try (ByteArrayInputStream input = new ByteArrayInputStream(image)) {
            // 자바 표준 기능으로 스트림 앞부분을 읽어 파일 형식을 추정합니다.
            String type = URLConnection.guessContentTypeFromStream(input);
            // 자바가 형식을 찾지 못하면 JPEG의 시작 바이트(FF D8 FF)를 직접 확인합니다.
            if (type == null && input.read() == 0xFF && input.read() == 0xD8 && input.read() == 0xFF) {
                type = "image/jpeg";
            }
            // 허용된 형식이면 OpenAI에 보낼 Content-Type 값으로 바꿉니다.
            if ("image/jpeg".equals(type) || "image/png".equals(type) || "image/gif".equals(type)) {
                return MediaType.parseMediaType(type);
            }
        // 읽는 중 오류가 발생하면 사용자에게 입력 사진 오류로 알려 줍니다.
        } catch (IOException exception) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "전신 사진을 읽을 수 없어요.", exception);
        }
        // 끝까지 지원하는 형식으로 판별되지 않으면 업로드를 거절합니다.
        throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "JPG, PNG, GIF 사진을 올려 주세요.", null);
    }
}
