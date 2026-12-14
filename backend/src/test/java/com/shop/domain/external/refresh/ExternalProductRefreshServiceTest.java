package com.shop.domain.external.refresh;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import com.shop.domain.external.autoimport.ExternalAutoImportRepository;
import com.shop.domain.external.dto.ExternalProductDetail;
import com.shop.domain.external.refresh.ExternalProductRefreshService.Decision;
import com.shop.domain.external.refresh.RefreshRunResult.Status;
import com.shop.domain.external.service.ExternalProductService;
import com.shop.domain.groupbuy.repository.GroupBuyRepository;
import com.shop.domain.product.service.ProductService;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;

/** 갱신 판단 규칙 단위 테스트 (DB·외부 API 없음). 실제 흐름은 ExternalProductRefreshIntegrationTest */
class ExternalProductRefreshServiceTest {

    private static final String AUTO = "Vinyl, LP / Label / 1997";

    @Test
    @DisplayName("꺼져 있으면(enabled=false) 아무것도 하지 않는다: DB·외부 API·상품 서비스 모두 안 부른다")
    void disabledDoesNothing() {
        ExternalProductService external = mock(ExternalProductService.class);
        ProductService productService = mock(ProductService.class);
        ExternalProductSyncRepository syncRepository = mock(ExternalProductSyncRepository.class);
        ExternalAutoImportRepository autoImportRepository = mock(ExternalAutoImportRepository.class);
        GroupBuyRepository groupBuyRepository = mock(GroupBuyRepository.class);
        ExternalProductRefreshService service = new ExternalProductRefreshService(
                new ExternalProductRefreshProperties(false, Duration.ofMinutes(10), Duration.ofHours(1), 10, 10,
                        Duration.ofHours(5), Duration.ofHours(6), 2, 100),
                external, productService, syncRepository, autoImportRepository, groupBuyRepository,
                mock(PlatformTransactionManager.class), Clock.systemUTC());

        assertThat(service.runOnce().status()).isEqualTo(Status.DISABLED);
        verifyNoInteractions(external, productService, syncRepository, autoImportRepository, groupBuyRepository);
    }

    @Test
    @DisplayName("외부 값이 그대로면 아무것도 바꾸지 않는다")
    void unchanged() {
        Decision d = decide(imported("A - B", AUTO), "A - B", AUTO, detail("A", "B", "Label"));

        assertThat(d.changed()).isFalse();
        assertThat(d.syncedName()).isEqualTo("A - B");
        assertThat(d.syncedDescription()).isEqualTo(AUTO);
    }

    @Test
    @DisplayName("외부 이름·레이블이 바뀌면 이름·자동 설명을 바꾸고, 새 값을 기준값으로 기록한다")
    void changed() {
        Decision d = decide(imported("A - B", AUTO), "A - B", AUTO, detail("A", "B (Remaster)", "New Label"));

        assertThat(d.newName()).isEqualTo("A - B (Remaster)");
        assertThat(d.newDescription()).isEqualTo("Vinyl, LP / New Label / 1997");
        assertThat(d.syncedName()).isEqualTo("A - B (Remaster)");
        assertThat(d.syncedDescription()).isEqualTo("Vinyl, LP / New Label / 1997");
    }

    @Test
    @DisplayName("관리자가 고친 이름은 덮어쓰지 않는다 (기준값도 그대로 → 다음에도 안 바꿈)")
    void adminEditedName() {
        Decision d = decide(imported("A - B", AUTO), "관리자가 바꾼 이름", AUTO, detail("A", "C", "Label"));

        assertThat(d.newName()).isNull();
        assertThat(d.nameEditedByAdmin()).isTrue();
        assertThat(d.syncedName()).isEqualTo("A - B");
    }

    @Test
    @DisplayName("관리자가 직접 쓴 설명(syncedDescription=null)이나 고친 설명은 덮어쓰지 않는다")
    void manualDescription() {
        Decision custom = decide(imported("A - B", null), "A - B", "직접 쓴 설명", detail("A", "B", "New"));
        assertThat(custom.newDescription()).isNull();
        assertThat(custom.syncedDescription()).isNull();

        Decision edited = decide(imported("A - B", AUTO), "A - B", "관리자가 고친 설명", detail("A", "B", "New"));
        assertThat(edited.newDescription()).isNull();
        assertThat(edited.syncedDescription()).isEqualTo(AUTO);
    }

    @Test
    @DisplayName("기존 상품(backfill) 첫 갱신: 지금 설명이 자동 설명과 같으면 그때부터 관리, 다르면 관리 안 함")
    void backfillAdoptsAutoDescription() {
        ExternalProductSync backfill = ExternalProductSync.backfill(1L, "discogs", "1", "A - B");

        assertThat(decide(backfill, "A - B", AUTO, detail("A", "B", "Label")).syncedDescription()).isEqualTo(AUTO);
        assertThat(decide(backfill, "A - B", "직접 쓴 설명", detail("A", "B", "Label")).syncedDescription())
                .isNull();
    }

    @Test
    @DisplayName("외부 값이 비면(이름 없음·설명을 만들 수 없음) 지우지 않는다")
    void emptyExternalValuesKeepCurrent() {
        ExternalProductDetail empty = new ExternalProductDetail("discogs", "1", "", null, List.of(), null, null, "",
                null, null, null, null, List.of(), null, false, null);

        Decision d = decide(imported("A - B", AUTO), "A - B", AUTO, empty);

        assertThat(d.changed()).isFalse();
        assertThat(d.syncedName()).isEqualTo("A - B");
        assertThat(d.syncedDescription()).isEqualTo(AUTO);
    }

    @Test
    @DisplayName("100자가 넘는 외부 이름은 가져오기와 같이 100자(…)로 자른다")
    void truncatesLongName() {
        Decision d = decide(imported("A - B", AUTO), "A - B", AUTO, detail("A", "x".repeat(200), "Label"));

        assertThat(d.newName()).hasSize(100).endsWith("…");
    }

    private static Decision decide(ExternalProductSync sync, String name, String description,
                                   ExternalProductDetail detail) {
        return ExternalProductRefreshService.decide(sync, name, description, detail);
    }

    private static ExternalProductSync imported(String name, String autoDescription) {
        return ExternalProductSync.imported(1L, "discogs", "1", name, autoDescription, LocalDateTime.now());
    }

    private static ExternalProductDetail detail(String artist, String title, String label) {
        return new ExternalProductDetail("discogs", "1", artist + " - " + title, null, List.of(), "US", "미국",
                "Vinyl, LP", null, null, null, 1997, List.of(label), "https://www.discogs.com/release/1", false,
                null);
    }
}
