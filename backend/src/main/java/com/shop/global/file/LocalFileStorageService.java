package com.shop.global.file;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.regex.Pattern;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

/**
 * 로컬 업로드 폴더에 저장한다 (개발용). 공개 URL은 /uploads/{directory}/{UUID}.{extension}이고,
 * FileStorageConfig가 이 URL을 업로드 폴더의 파일로 연결한다.
 * 경로 조작 방지: directory·extension 형식을 먼저 검사하고, 최종 경로를 normalize해서 업로드 폴더 안인지 한 번 더 확인한다.
 */
@Slf4j
@Service
public class LocalFileStorageService implements FileStorageService {

    /** 공개 URL 경로. SecurityConfig(GET 공개)와 FileStorageConfig(파일 연결)가 같이 쓴다 */
    public static final String URL_PATH = "/uploads";

    private static final String URL_PREFIX = URL_PATH + "/";
    private static final Pattern DIRECTORY = Pattern.compile("[a-z0-9_-]+(/[a-z0-9_-]+)*");
    private static final Pattern EXTENSION = Pattern.compile("[a-z0-9]{1,10}");

    private final Path root;

    public LocalFileStorageService(FileStorageProperties properties) {
        this.root = properties.uploadRoot();
    }

    @Override
    public String store(MultipartFile file, String directory, String extension) {
        if (directory == null || !DIRECTORY.matcher(directory).matches()) {
            throw new IllegalArgumentException("저장 폴더 이름이 올바르지 않습니다: " + directory);
        }
        if (extension == null || !EXTENSION.matcher(extension).matches()) {
            throw new IllegalArgumentException("확장자가 올바르지 않습니다: " + extension);
        }
        String relativePath = directory + "/" + UUID.randomUUID() + "." + extension;
        Path target = resolveInsideRoot(relativePath);
        try (InputStream in = file.getInputStream()) {
            Files.createDirectories(target.getParent());
            Files.copy(in, target);
        } catch (IOException e) {
            throw new UncheckedIOException("파일 저장에 실패했습니다: " + relativePath, e);
        }
        return URL_PREFIX + relativePath;
    }

    @Override
    public void delete(String fileUrl) {
        if (fileUrl == null || !fileUrl.startsWith(URL_PREFIX)) {
            return;
        }
        Path target = resolveInsideRoot(fileUrl.substring(URL_PREFIX.length()));
        try {
            Files.deleteIfExists(target);
        } catch (IOException e) {
            // 정리용 삭제라 실패해도 요청은 그대로 진행한다 (파일이 남을 뿐)
            log.warn("[LocalFileStorageService] 파일 삭제 실패: {}", target, e);
        }
    }

    /** 업로드 폴더 기준 상대 경로를 절대 경로로 바꾼다. normalize 결과가 업로드 폴더 밖이거나 폴더 자체면 거부 */
    private Path resolveInsideRoot(String relativePath) {
        if (relativePath.isBlank() || relativePath.contains("\\")) {
            throw new IllegalArgumentException("파일 경로가 올바르지 않습니다: " + relativePath);
        }
        Path target = root.resolve(relativePath).normalize();
        if (!target.startsWith(root) || target.equals(root)) {
            throw new IllegalArgumentException("업로드 폴더 밖의 경로입니다: " + relativePath);
        }
        return target;
    }
}
