package com.shop.domain.product;

import static com.shop.domain.product.ProductImageUploadIntegrationTest.jpg;
import static com.shop.domain.product.ProductImageUploadIntegrationTest.png;
import static com.shop.domain.product.ProductImageUploadIntegrationTest.webp;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.shop.domain.product.exception.ProductErrorCode;
import com.shop.domain.product.support.ImageFileValidator;
import com.shop.domain.product.support.ImageFileValidator.ImageType;
import com.shop.global.exception.CustomException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

/** 이미지 형식 검사: 확장자·Content-Type·시그니처 (실패 케이스는 ProductImageUploadIntegrationTest 4번) */
class ImageFileValidatorTest {

    @Test
    @DisplayName("1. jpg·jpeg·png·webp 허용. 확장자 대소문자, Content-Type 대소문자·파라미터는 무시. jpeg는 jpg로 저장")
    void allowed() {
        assertThat(validate("a.jpg", "image/jpeg", jpg(10))).isEqualTo(ImageType.JPEG);
        assertThat(validate("a.JPEG", "IMAGE/JPEG; charset=binary", jpg(10)).extension()).isEqualTo("jpg");
        assertThat(validate("dir/a.b.Png", "image/png", png(10)).extension()).isEqualTo("png");
        assertThat(validate("a.webp", "image/webp", webp(16)).extension()).isEqualTo("webp");
    }

    @Test
    @DisplayName("2. 정확히 5MB는 통과, 5MB+1바이트는 PRODUCT_003 (메시지 앞에 필드 이름)")
    void maxSize() {
        assertThat(validate("a.jpg", "image/jpeg", jpg((int) ImageFileValidator.MAX_FILE_SIZE))).isEqualTo(ImageType.JPEG);

        assertThatThrownBy(() -> validate("a.jpg", "image/jpeg", jpg((int) ImageFileValidator.MAX_FILE_SIZE + 1)))
                .isInstanceOf(CustomException.class)
                .hasMessage("files[0]: " + ProductErrorCode.IMAGE_SIZE_EXCEEDED.getMessage())
                .extracting(e -> ((CustomException) e).getErrorCode())
                .isEqualTo(ProductErrorCode.IMAGE_SIZE_EXCEEDED);
    }

    @Test
    @DisplayName("3. 원래 파일명·Content-Type이 없으면 PRODUCT_002")
    void missingNameOrType() {
        assertThatThrownBy(() -> validate(null, "image/jpeg", jpg(10)))
                .extracting(e -> ((CustomException) e).getErrorCode())
                .isEqualTo(ProductErrorCode.UNSUPPORTED_IMAGE_TYPE);
        assertThatThrownBy(() -> validate("a.jpg", null, jpg(10)))
                .extracting(e -> ((CustomException) e).getErrorCode())
                .isEqualTo(ProductErrorCode.UNSUPPORTED_IMAGE_TYPE);
    }

    private static ImageType validate(String filename, String contentType, byte[] bytes) {
        return ImageFileValidator.validate(new MockMultipartFile("files", filename, contentType, bytes), "files[0]");
    }
}
