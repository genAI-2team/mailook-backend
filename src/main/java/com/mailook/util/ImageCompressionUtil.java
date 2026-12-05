package com.mailook.util;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Locale;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;

import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import net.coobird.thumbnailator.Thumbnails;

@Component
public class ImageCompressionUtil {

    // 최대 허용 용량: 500KiB
    private static final long MAX_SIZE = 500 * 1024;

    // 최대 이미지 해상도
    private static final int MAX_DIMENSION = 1024;

    /**
     * 옷장에 저장할 사진이다. GIF를 포함한 움직이는 사진은 첫 장면만 읽고, JPG·PNG·WEBP와 함께 WebP로 줄여 돌려준다.
     */
    public byte[] compressToWebp(MultipartFile file) throws IOException {
        BufferedImage image = readFirstFrame(file);
        // 긴 변이 1024를 넘지 않게 시작한 뒤, 500KiB 안에 들면 그 파일을 쓴다.
        int dimension = Math.min(MAX_DIMENSION, Math.max(image.getWidth(), image.getHeight()));
        float quality = 0.8f;

        for (int i = 0; i < 15; i++) {
            byte[] webp = writeWebp(image, Math.max(1, dimension), quality);
            if (webp.length <= MAX_SIZE) {
                return webp;
            }
            if (quality > 0.5f) {
                quality -= 0.1f;
            } else {
                dimension = Math.max(1, (int) (dimension * 0.85));
            }
        }
        throw new IOException("이미지 압축에 실패했습니다.");
    }

    // 분류에 보낼 때만 JPEG로 줄인다. 옷장에 저장하는 파일은 compressToWebp를 쓴다.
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

    // ImageIO.read는 GIF의 첫 장면만 돌려준다. 뒤 장면은 저장하지 않는다.
    private static BufferedImage readFirstFrame(MultipartFile file) throws IOException {
        BufferedImage image;
        try (var input = file.getInputStream()) {
            image = ImageIO.read(input);
        }
        if (image == null) {
            throw new IOException("지원하지 않는 이미지입니다.");
        }
        return image;
    }

    private static byte[] writeWebp(BufferedImage image, int dimension, float quality) throws IOException {
        BufferedImage resized = Thumbnails.of(toRgb(image))
                .size(dimension, dimension)
                .asBufferedImage();
        var writers = ImageIO.getImageWritersByMIMEType("image/webp");
        ImageWriter writer = writers.hasNext() ? writers.next() : null;
        if (writer == null) {
            throw new IOException("WebP로 저장할 수 없습니다.");
        }
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (ImageOutputStream imageOutput = ImageIO.createImageOutputStream(output)) {
            if (imageOutput == null) {
                throw new IOException("WebP로 저장할 수 없습니다.");
            }
            ImageWriteParam param = writer.getDefaultWriteParam();
            param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            String[] types = param.getCompressionTypes();
            if (types != null && types.length > 0) {
                String lossy = types[0];
                for (String type : types) {
                    if (type != null && type.toLowerCase(Locale.ROOT).contains("lossy")) {
                        lossy = type;
                        break;
                    }
                }
                param.setCompressionType(lossy);
            }
            param.setCompressionQuality(quality);
            writer.setOutput(imageOutput);
            writer.write(null, new IIOImage(resized, null, null), param);
        } finally {
            writer.dispose();
        }
        return output.toByteArray();
    }

    // GIF 첫 장면은 팔레트 색이라 WebP로 쓰기 전에 RGB로 옮긴다.
    private static BufferedImage toRgb(BufferedImage image) {
        int type = image.getColorModel().hasAlpha() ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB;
        if (image.getType() == type) {
            return image;
        }
        BufferedImage copy = new BufferedImage(image.getWidth(), image.getHeight(), type);
        Graphics2D graphics = copy.createGraphics();
        try {
            graphics.drawImage(image, 0, 0, null);
        } finally {
            graphics.dispose();
        }
        return copy;
    }
}
