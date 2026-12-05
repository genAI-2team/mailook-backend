package com.mailook.util;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

import javax.imageio.ImageIO;

import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import net.coobird.thumbnailator.Thumbnails;

@Component
public class ImageCompressionUtil {

    // 최대 허용 용량: 500KiB
    private static final long MAX_SIZE = 500 * 1024;

    // 최대 이미지 해상도
    private static final int MAX_DIMENSION = 1024;
    private static final int THUMBNAIL_MAX_DIMENSION = 480;

    public byte[] createThumbnail(byte[] imageBytes) throws IOException {
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(imageBytes));
        if (image == null) {
            throw new IOException("지원하지 않는 이미지입니다.");
        }

        ByteArrayOutputStream output = new ByteArrayOutputStream();
        Thumbnails.of(image)
                .size(Math.min(image.getWidth(), THUMBNAIL_MAX_DIMENSION),
                        Math.min(image.getHeight(), THUMBNAIL_MAX_DIMENSION))
                .outputFormat("jpg")
                .outputQuality(0.75)
                .toOutputStream(output);
        return output.toByteArray();
    }

    public byte[] compressImage(MultipartFile file)
            throws IOException {

        BufferedImage image;

        try (var input = file.getInputStream()) {
            image = ImageIO.read(input);
        }

        if (image == null) {
            throw new IOException("지원하지 않는 이미지입니다.");
        }

        // 이미 압축 기준을 충족하면 추가 압축 생략
        if (file.getSize() <= MAX_SIZE
                && image.getWidth() <= MAX_DIMENSION
                && image.getHeight() <= MAX_DIMENSION) {

            return file.getBytes();
        }

        // 기준 초과 시 이미지 압축
        double quality = 0.8;
        int dimension = MAX_DIMENSION;

        for (int i = 0; i < 15; i++) {

            ByteArrayOutputStream output =
                    new ByteArrayOutputStream();

            Thumbnails.of(image)
                    .size(dimension, dimension)
                    .outputFormat("jpg")
                    .outputQuality(quality)
                    .toOutputStream(output);

            byte[] compressed = output.toByteArray();

            if (compressed.length <= MAX_SIZE) {
                return compressed;
            }

            // 품질을 낮춰도 부족하면 해상도 축소
            if (quality > 0.5) {
                quality -= 0.1;
            } else {
                dimension = (int) (dimension * 0.85);
            }
        }

        throw new IOException("이미지 압축에 실패했습니다.");
    }
}
