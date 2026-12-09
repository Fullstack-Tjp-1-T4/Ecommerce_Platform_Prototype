package com.shop.domain.product.support;

import com.shop.domain.product.exception.ProductErrorCode;
import com.shop.global.exception.CustomException;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import org.springframework.web.multipart.MultipartFile;

/**
 * 상품 이미지 파일 검사 (설계서 9-2장).
 * 확장자·Content-Type·파일 앞부분(시그니처)이 모두 같은 형식(jpg·png·webp)이어야 한다. 하나라도 안 맞으면 PRODUCT_002.
 * 크기는 Spring 업로드 제한(5MB, 400 COMMON_001)이 먼저 막고, 여기서 한 번 더 확인한다(안전장치, PRODUCT_003).
 */
public final class ImageFileValidator {

    /** 파일 1개 최대 크기. application.yml spring.servlet.multipart.max-file-size와 같게 둔다 */
    public static final long MAX_FILE_SIZE = 5L * 1024 * 1024;

    private static final int SIGNATURE_LENGTH = 12;

    private ImageFileValidator() {
    }

    /** 허용 이미지 형식. extension은 저장할 때 쓰는 확장자 (jpeg도 jpg로 저장) */
    public enum ImageType {
        JPEG("jpg", "image/jpeg", Set.of("jpg", "jpeg")),
        PNG("png", "image/png", Set.of("png")),
        WEBP("webp", "image/webp", Set.of("webp"));

        private static final byte[] JPEG_SIGNATURE = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF};
        private static final byte[] PNG_SIGNATURE = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'};
        private static final byte[] RIFF = "RIFF".getBytes(StandardCharsets.US_ASCII);
        private static final byte[] WEBP_MARK = "WEBP".getBytes(StandardCharsets.US_ASCII);

        private final String extension;
        private final String contentType;
        private final Set<String> extensions;

        ImageType(String extension, String contentType, Set<String> extensions) {
            this.extension = extension;
            this.contentType = contentType;
            this.extensions = extensions;
        }

        public String extension() {
            return extension;
        }

        private boolean matchesSignature(byte[] head) {
            return switch (this) {
                case JPEG -> startsWith(head, 0, JPEG_SIGNATURE);
                case PNG -> startsWith(head, 0, PNG_SIGNATURE);
                // RIFF [4바이트 크기] WEBP
                case WEBP -> startsWith(head, 0, RIFF) && startsWith(head, 8, WEBP_MARK);
            };
        }

        private static ImageType fromExtension(String extension) {
            return Arrays.stream(values())
                    .filter(type -> type.extensions.contains(extension))
                    .findFirst()
                    .orElse(null);
        }
    }

    /**
     * 파일을 검사하고 형식을 돌려준다. field는 에러 메시지 앞에 붙는 이름 (예: "files[0]").
     * 빈 파일(0바이트) 검사는 호출하는 쪽에서 먼저 한다.
     */
    public static ImageType validate(MultipartFile file, String field) {
        if (file.getSize() > MAX_FILE_SIZE) {
            throw error(ProductErrorCode.IMAGE_SIZE_EXCEEDED, field);
        }
        ImageType type = ImageType.fromExtension(extensionOf(file.getOriginalFilename()));
        if (type == null
                || !type.contentType.equals(normalizeContentType(file.getContentType()))
                || !type.matchesSignature(readHead(file))) {
            throw error(ProductErrorCode.UNSUPPORTED_IMAGE_TYPE, field);
        }
        return type;
    }

    /** 원래 파일명의 마지막 점 뒤 (소문자). 경로가 붙어 있어도 확장자만 본다. 없으면 빈 문자열 */
    private static String extensionOf(String filename) {
        if (filename == null) {
            return "";
        }
        int dot = filename.lastIndexOf('.');
        return dot < 0 ? "" : filename.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    /** "image/JPEG; charset=..." → "image/jpeg" */
    private static String normalizeContentType(String contentType) {
        if (contentType == null) {
            return "";
        }
        int semicolon = contentType.indexOf(';');
        String mediaType = semicolon < 0 ? contentType : contentType.substring(0, semicolon);
        return mediaType.strip().toLowerCase(Locale.ROOT);
    }

    private static byte[] readHead(MultipartFile file) {
        try (InputStream in = file.getInputStream()) {
            return in.readNBytes(SIGNATURE_LENGTH);
        } catch (IOException e) {
            throw new UncheckedIOException("업로드 파일을 읽지 못했습니다.", e);
        }
    }

    private static boolean startsWith(byte[] data, int offset, byte[] prefix) {
        if (data.length < offset + prefix.length) {
            return false;
        }
        return Arrays.equals(data, offset, offset + prefix.length, prefix, 0, prefix.length);
    }

    private static CustomException error(ProductErrorCode errorCode, String field) {
        return new CustomException(errorCode, field + ": " + errorCode.getMessage());
    }
}
