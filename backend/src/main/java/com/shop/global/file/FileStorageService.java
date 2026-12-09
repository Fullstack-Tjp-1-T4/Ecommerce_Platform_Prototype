package com.shop.global.file;

import org.springframework.web.multipart.MultipartFile;

/**
 * 업로드 파일 저장 (설계서 3장·9-2장, C15).
 * - 개발: LocalFileStorageService (로컬 업로드 폴더)
 * - 배포: S3 구현을 같은 인터페이스로 추가한다 (C21). 사용하는 쪽(상품 이미지·리뷰 사진)은 바꾸지 않는다.
 * 형식·크기 검사는 사용하는 쪽에서 먼저 한다. 여기서는 저장 위치만 책임진다.
 */
public interface FileStorageService {

    /**
     * 파일을 {directory}/{UUID}.{extension}으로 저장하고 공개 URL을 돌려준다. 원래 파일명은 쓰지 않는다.
     * 예: {@code store(file, "products/12", "jpg")} → "/uploads/products/12/550e8400-….jpg"
     *
     * @param directory 영문 소문자·숫자·-·_ 로 된 경로 (구분자 /). "..", 절대 경로, 빈 값은 IllegalArgumentException
     * @param extension 영문 소문자·숫자 1~10자 (점 없이)
     */
    String store(MultipartFile file, String directory, String extension);

    /**
     * store가 돌려준 URL의 파일을 지운다. 없는 파일이나 이 저장소의 URL이 아니면(예: 외부 https 주소) 아무것도 하지 않는다.
     * 업로드 폴더 밖을 가리키면 IllegalArgumentException.
     */
    void delete(String fileUrl);
}
