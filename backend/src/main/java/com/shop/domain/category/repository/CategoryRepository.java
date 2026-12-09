package com.shop.domain.category.repository;

import com.shop.domain.category.entity.Category;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CategoryRepository extends JpaRepository<Category, Long> {

    /** 같은 이름(대소문자 무시)이 있는지. DB 정렬 규칙과 상관없이 같은 결과가 나오도록 명시적으로 무시한다 */
    boolean existsByNameIgnoreCase(String name);
}
