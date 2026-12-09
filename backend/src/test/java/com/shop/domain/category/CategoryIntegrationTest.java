package com.shop.domain.category;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.shop.domain.category.entity.Category;
import com.shop.domain.category.exception.CategoryErrorCode;
import com.shop.domain.category.repository.CategoryRepository;
import com.shop.domain.category.service.CategoryService;
import com.shop.domain.groupbuy.support.TestClockConfig;
import com.shop.global.exception.CustomException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

/** 카테고리 목록 API와 CATEGORY_001 통합 테스트 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestClockConfig.class)
class CategoryIntegrationTest {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    CategoryRepository categoryRepository;

    @Autowired
    CategoryService categoryService;

    @BeforeEach
    void setUp() {
        jdbcTemplate.update("delete from cart_item");
        jdbcTemplate.update("delete from review");
        jdbcTemplate.update("delete from product_image");
        jdbcTemplate.update("delete from group_buy");
        jdbcTemplate.update("delete from product");
        categoryRepository.deleteAllInBatch();
    }

    @Test
    @DisplayName("1. GET /api/categories는 토큰 없이 200, id 순으로 전체 목록")
    void getCategories() throws Exception {
        Category figure = categoryRepository.save(Category.create("피규어"));
        Category shoes = categoryRepository.save(Category.create("신발"));

        mockMvc.perform(get("/api/categories"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.length()").value(2))
                .andExpect(jsonPath("$.data[0].categoryId").value(figure.getId().intValue()))
                .andExpect(jsonPath("$.data[0].name").value("피규어"))
                .andExpect(jsonPath("$.data[1].categoryId").value(shoes.getId().intValue()))
                .andExpect(jsonPath("$.data[1].name").value("신발"));
    }

    @Test
    @DisplayName("2. 카테고리가 없으면 빈 배열")
    void emptyCategories() throws Exception {
        mockMvc.perform(get("/api/categories"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(0));
    }

    @Test
    @DisplayName("3. findCategory: 있으면 엔티티, 없으면 404 CATEGORY_001")
    void findCategory() {
        Category figure = categoryRepository.save(Category.create("피규어"));
        assertThat(categoryService.findCategory(figure.getId()).getName()).isEqualTo("피규어");

        assertThatThrownBy(() -> categoryService.findCategory(999_999L))
                .isInstanceOfSatisfying(CustomException.class, e -> {
                    assertThat(e.getErrorCode()).isEqualTo(CategoryErrorCode.CATEGORY_NOT_FOUND);
                    assertThat(e.getErrorCode().getStatus()).isEqualTo(HttpStatus.NOT_FOUND);
                    assertThat(e.getErrorCode().getCode()).isEqualTo("CATEGORY_001");
                    assertThat(e.getErrorCode().getMessage()).isEqualTo("카테고리를 찾을 수 없습니다.");
                });
    }
}
