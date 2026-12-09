package com.shop.domain.category;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;

import com.shop.domain.category.dto.CategoryCreateRequest;
import com.shop.domain.category.exception.CategoryErrorCode;
import com.shop.domain.category.repository.CategoryRepository;
import com.shop.domain.category.service.CategoryService;
import com.shop.global.exception.CustomException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

@ExtendWith(MockitoExtension.class)
class CategoryServiceTest {

    @Mock
    CategoryRepository categoryRepository;

    @InjectMocks
    CategoryService categoryService;

    @Test
    @DisplayName("동시 요청으로 중복 확인을 통과해도, saveAndFlush의 UNIQUE 위반은 CATEGORY_002로 바뀐다")
    void concurrentDuplicate() {
        given(categoryRepository.existsByNameIgnoreCase("스포츠")).willReturn(false);
        given(categoryRepository.saveAndFlush(any())).willThrow(new DataIntegrityViolationException("Duplicate entry"));

        assertThatThrownBy(() -> categoryService.createCategory(new CategoryCreateRequest(" 스포츠 ")))
                .isInstanceOf(CustomException.class)
                .extracting("errorCode")
                .isEqualTo(CategoryErrorCode.DUPLICATE_CATEGORY_NAME);
    }
}
