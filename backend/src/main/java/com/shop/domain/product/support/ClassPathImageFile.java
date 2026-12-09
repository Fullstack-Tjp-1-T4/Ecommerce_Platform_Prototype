package com.shop.domain.product.support;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import org.springframework.core.io.ClassPathResource;
import org.springframework.web.multipart.MultipartFile;

/**
 * 클래스패스의 PNG 파일을 업로드 파일(MultipartFile)처럼 쓰게 감싼다.
 * dev 시연 데이터(DevCatalogInitializer)가 관리자 업로드와 같은 ProductImageService로 이미지를 등록할 때 쓴다.
 */
public class ClassPathImageFile implements MultipartFile {

    private static final String CONTENT_TYPE = "image/png";

    private final String filename;
    private final byte[] content;

    private ClassPathImageFile(String filename, byte[] content) {
        this.filename = filename;
        this.content = content;
    }

    /** 예: {@code of("sample-images/pot-1.png")}. 파일이 없으면 UncheckedIOException */
    public static ClassPathImageFile of(String path) {
        ClassPathResource resource = new ClassPathResource(path);
        try (InputStream in = resource.getInputStream()) {
            return new ClassPathImageFile(resource.getFilename(), in.readAllBytes());
        } catch (IOException e) {
            throw new UncheckedIOException("클래스패스 이미지를 읽지 못했습니다: " + path, e);
        }
    }

    public static boolean exists(String path) {
        return new ClassPathResource(path).exists();
    }

    @Override
    public String getName() {
        return "files";
    }

    @Override
    public String getOriginalFilename() {
        return filename;
    }

    @Override
    public String getContentType() {
        return CONTENT_TYPE;
    }

    @Override
    public boolean isEmpty() {
        return content.length == 0;
    }

    @Override
    public long getSize() {
        return content.length;
    }

    @Override
    public byte[] getBytes() {
        return content.clone();
    }

    @Override
    public InputStream getInputStream() {
        return new ByteArrayInputStream(content);
    }

    @Override
    public void transferTo(File dest) throws IOException {
        Files.write(dest.toPath(), content);
    }
}
