package com.shop.domain.product;

import static org.assertj.core.api.Assertions.assertThat;

import com.shop.domain.category.entity.Category;
import com.shop.domain.category.repository.CategoryRepository;
import com.shop.domain.product.entity.ItemCondition;
import com.shop.domain.product.entity.Product;
import com.shop.domain.product.entity.ProductImage;
import com.shop.domain.product.exception.ProductErrorCode;
import com.shop.domain.product.repository.ProductImageRepository;
import com.shop.domain.product.repository.ProductRepository;
import com.shop.domain.product.service.ProductImageService;
import com.shop.global.exception.CustomException;
import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.util.FileSystemUtils;

/**
 * 같은 상품의 이미지 작업을 두 관리자가 동시에 할 때 (상품 행 잠금 findProductForUpdate).
 * 첫 번째 요청이 이미지를 읽은 직후 잠깐 멈추게 해서, 두 번째 요청이 그 사이에 끼어드는 상황을 매번 똑같이 만든다.
 * - 잠금이 있으면 두 번째 요청은 첫 번째가 커밋될 때까지 기다린다 (첫 번째는 멈춤 시간이 지나면 그대로 진행).
 * - 잠금이 없으면 두 번째 요청이 먼저 커밋되고, 첫 번째는 이미 바뀐 행을 고치려다 실패하거나 순서가 섞인다.
 * 멈추는 곳은 PauseHook이 감싼 ProductImageRepository의 읽기 메서드다 (Spring Data 레포지토리는 인터페이스라 Mockito spy로는 진짜 메서드를 부를 수 없다).
 */
@SpringBootTest
@Import(ProductImageConcurrencyTest.PauseHookConfig.class)
@ActiveProfiles("test")
@TestPropertySource(properties = "app.file.upload-dir=" + ProductImageConcurrencyTest.UPLOAD_DIR)
class ProductImageConcurrencyTest {

    static final String UPLOAD_DIR = "build/test-uploads-concurrency";

    /** 첫 번째 요청이 멈춰 있는 최대 시간. 잠금이 있으면 두 번째 요청이 끝날 수 없으므로 이만큼 기다린 뒤 진행한다 */
    private static final long PAUSE_MILLIS = 1_000;

    @Autowired ProductImageService productImageService;
    @Autowired JdbcTemplate jdbcTemplate;
    @Autowired CategoryRepository categoryRepository;
    @Autowired ProductRepository productRepository;
    @Autowired ProductImageRepository productImageRepository;

    Product product;
    List<ProductImage> images;

    @BeforeEach
    void setUp() throws IOException {
        PauseHook.reset();
        cleanUp();
        Category category = categoryRepository.save(Category.create("피규어"));
        product = productRepository.save(Product.create(category, "한정판 로봇 피규어", "설명",
                "/uploads/test/a.jpg", ItemCondition.NEW));
        images = productImageRepository.saveAll(List.of(
                ProductImage.create(product, "/uploads/test/a.jpg", 1),
                ProductImage.create(product, "/uploads/test/b.jpg", 2),
                ProductImage.create(product, "/uploads/test/c.jpg", 3)));
    }

    @AfterEach
    void tearDown() throws IOException {
        PauseHook.reset();
        cleanUp();
    }

    @Test
    @DisplayName("1. 같은 이미지를 동시에 삭제 → 한 요청만 성공, 다른 요청은 404 PRODUCT_004 (500 없음)")
    void deleteSameImageConcurrently() throws Exception {
        PauseHook.pauseAfter("findByIdAndProductId");
        Long imageId = images.get(0).getId();

        List<Object> results = race(
                () -> productImageService.deleteImage(product.getId(), imageId),
                () -> productImageService.deleteImage(product.getId(), imageId));

        assertThat(results).filteredOn(List.class::isInstance).as("성공한 요청").hasSize(1);
        assertThat(results).filteredOn(r -> !(r instanceof List)).singleElement()
                .satisfies(failure -> assertThat(errorCodeOf(failure))
                        .as("실패한 요청은 404 PRODUCT_004여야 한다: %s", failure)
                        .isEqualTo(ProductErrorCode.PRODUCT_IMAGE_NOT_FOUND));
        assertThat(sortOrders()).containsExactly(2, 3);
        assertThat(thumbnailUrl()).isEqualTo("/uploads/test/b.jpg");
    }

    // ---- 경쟁 상황 만들기 ----

    /** 첫 번째 요청이 읽은 직후 두 번째 요청을 보낸다. 결과는 [첫 번째, 두 번째] (예외는 그대로 담는다) */
    List<Object> race(Callable<Object> first, Callable<Object> second) throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Future<Object> firstResult = executor.submit(() -> {
                PauseHook.pausedThread.set(Thread.currentThread());
                return callCatching(first);
            });
            if (!PauseHook.firstRead.await(10, TimeUnit.SECONDS)) {
                throw new AssertionError("첫 번째 요청이 이미지를 읽고 멈추지 않았다. 첫 번째 결과: "
                        + (firstResult.isDone() ? firstResult.get() : "아직 실행 중"));
            }
            Future<Object> secondResult = executor.submit(() -> {
                try {
                    return callCatching(second);
                } finally {
                    PauseHook.secondDone.countDown();
                }
            });
            return List.of(firstResult.get(20, TimeUnit.SECONDS), secondResult.get(20, TimeUnit.SECONDS));
        } finally {
            executor.shutdownNow();
        }
    }

    private static Object callCatching(Callable<Object> call) {
        try {
            return call.call();
        } catch (Exception e) {
            return e;
        }
    }

    static Object errorCodeOf(Object failure) {
        return failure instanceof CustomException e ? e.getErrorCode() : failure;
    }

    // ---- 확인·정리 ----

    List<Integer> sortOrders() {
        return productImageRepository.findByProductIdOrderBySortOrderAsc(product.getId()).stream()
                .map(ProductImage::getSortOrder).toList();
    }

    String thumbnailUrl() {
        return jdbcTemplate.queryForObject("select thumbnail_url from product where product_id = ?", String.class,
                product.getId());
    }

    private void cleanUp() throws IOException {
        jdbcTemplate.update("delete from review");
        jdbcTemplate.update("delete from payment_log");
        jdbcTemplate.update("delete from payment");
        jdbcTemplate.update("delete from order_item");
        jdbcTemplate.update("delete from orders");
        jdbcTemplate.update("delete from cart_item");
        jdbcTemplate.update("delete from product_image");
        jdbcTemplate.update("delete from group_buy");
        productRepository.deleteAllInBatch();
        categoryRepository.deleteAllInBatch();
        FileSystemUtils.deleteRecursively(Path.of(UPLOAD_DIR));
    }

    /** 첫 번째 요청 스레드가 정한 레포지토리 메서드를 부른 직후, 두 번째 요청이 끝날 때까지(최대 PAUSE_MILLIS) 멈춘다 */
    static final class PauseHook {
        static final AtomicReference<Thread> pausedThread = new AtomicReference<>();
        static volatile String methodName;
        static volatile CountDownLatch firstRead = new CountDownLatch(1);
        static volatile CountDownLatch secondDone = new CountDownLatch(1);

        static void pauseAfter(String repositoryMethod) {
            methodName = repositoryMethod;
        }

        static void reset() {
            methodName = null;
            pausedThread.set(null);
            firstRead = new CountDownLatch(1);
            secondDone = new CountDownLatch(1);
        }

        static void afterCall(String calledMethod) throws InterruptedException {
            if (calledMethod.equals(methodName) && Thread.currentThread() == pausedThread.get()) {
                firstRead.countDown();
                secondDone.await(PAUSE_MILLIS, TimeUnit.MILLISECONDS);
            }
        }
    }

    /** ProductImageRepository를 감싸 PauseHook을 끼운다 (이 테스트 클래스의 컨텍스트에서만) */
    @TestConfiguration
    static class PauseHookConfig {

        @Bean
        static BeanPostProcessor pauseHookRepositoryWrapper() {
            return new BeanPostProcessor() {
                @Override
                public Object postProcessAfterInitialization(Object bean, String beanName) {
                    if (!(bean instanceof ProductImageRepository repository)) {
                        return bean;
                    }
                    return Proxy.newProxyInstance(ProductImageRepository.class.getClassLoader(),
                            new Class<?>[] {ProductImageRepository.class}, (proxy, method, args) -> {
                                Object result;
                                try {
                                    result = method.invoke(repository, args);
                                } catch (InvocationTargetException e) {
                                    throw e.getCause();
                                }
                                PauseHook.afterCall(method.getName());
                                return result;
                            });
                }
            };
        }
    }
}
