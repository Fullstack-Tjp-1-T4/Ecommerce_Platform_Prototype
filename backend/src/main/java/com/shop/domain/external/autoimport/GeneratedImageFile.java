package com.shop.domain.external.autoimport;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import org.springframework.web.multipart.MultipartFile;

/**
 * 서버가 만든 이미지 바이트를 업로드 파일(MultipartFile)처럼 감싼다.
 * 관리자 업로드와 같은 ProductImageService(검사·저장·썸네일 지정)를 그대로 타게 하려고 쓴다.
 */
class GeneratedImageFile implements MultipartFile {

    private final String filename;
    private final String contentType;
    private final byte[] content;

    GeneratedImageFile(String filename, String contentType, byte[] content) {
        this.filename = filename;
        this.contentType = contentType;
        this.content = content;
    }

    static GeneratedImageFile png(String filename, byte[] content) {
        return new GeneratedImageFile(filename, "image/png", content);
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
        return contentType;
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
