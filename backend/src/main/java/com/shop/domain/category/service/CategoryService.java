package com.shop.domain.category.service;

import com.shop.domain.category.dto.CategoryResponse;
import com.shop.domain.category.entity.Category;
import com.shop.domain.category.exception.CategoryErrorCode;
import com.shop.domain.category.repository.CategoryRepository;
import com.shop.global.exception.CustomException;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class CategoryService {

    private final CategoryRepository categoryRepository;

    /**
     * 카테고리 엔티티 조회 (다른 도메인에서도 사용).
     * 예: {@code Category category = categoryService.findCategory(categoryId);}
     * 없으면 CATEGORY_001
     */
    public Category findCategory(Long categoryId) {
        return categoryRepository.findById(categoryId)
                .orElseThrow(() -> new CustomException(CategoryErrorCode.CATEGORY_NOT_FOUND));
    }

    /** 카테고리 전체 목록 (개수가 적어 페이징 없이 id 순) */
    public List<CategoryResponse> getCategories() {
        return categoryRepository.findAll(Sort.by(Sort.Direction.ASC, "id")).stream()
                .map(CategoryResponse::from)
                .toList();
    }
}
