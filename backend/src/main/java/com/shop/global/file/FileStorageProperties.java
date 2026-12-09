package com.shop.global.file;

import java.nio.file.Path;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * application.yml의 app.file.upload-dir = FILE_UPLOAD_DIR (기본 ./uploads, 서버 실행 폴더 기준).
 * 비어 있으면 실행 폴더 전체가 공개되지 않도록 기본값으로 되돌린다.
 */
@ConfigurationProperties(prefix = "app.file")
public record FileStorageProperties(String uploadDir) {

    static final String DEFAULT_UPLOAD_DIR = "./uploads";

    public FileStorageProperties {
        if (uploadDir == null || uploadDir.isBlank()) {
            uploadDir = DEFAULT_UPLOAD_DIR;
        }
    }

    /** 업로드 폴더의 절대 경로 (normalize 완료) */
    public Path uploadRoot() {
        return Path.of(uploadDir.strip()).toAbsolutePath().normalize();
    }
}
