package com.shop.global.file;

import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * GET /uploads/** 요청을 업로드 폴더의 파일로 연결한다 (저장한 이미지를 브라우저가 열 수 있게).
 * 비회원 GET 허용은 SecurityConfig.GET_PUBLIC. 없는 파일은 공통 404(COMMON_003).
 * Spring 정적 리소스 처리가 업로드 폴더 밖(../ 등) 요청을 막는다. 요청 로그 인터셉터는 기존 WebMvcConfig 그대로.
 */
@Configuration
@RequiredArgsConstructor
public class FileStorageConfig implements WebMvcConfigurer {

    private final FileStorageProperties properties;

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        // 폴더가 아직 없으면 toUri()에 끝 "/"가 안 붙어 파일로 취급되므로 직접 붙인다
        String location = properties.uploadRoot().toUri().toString();
        registry.addResourceHandler(LocalFileStorageService.URL_PATH + "/**")
                .addResourceLocations(location.endsWith("/") ? location : location + "/");
    }
}
