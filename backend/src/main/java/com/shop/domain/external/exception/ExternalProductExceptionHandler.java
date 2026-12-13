package com.shop.domain.external.exception;

import com.shop.global.response.ApiResponse;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * 외부 상품 전용 예외 응답. 이미 가져온 상품(409 EXTERNAL_005)은 data에 기존 productId를 담아,
 * 관리자 화면이 그 상품으로 바로 이동할 수 있게 한다. (나머지 예외는 GlobalExceptionHandler가 처리)
 */
@Slf4j
@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice
public class ExternalProductExceptionHandler {

    @ExceptionHandler(ExternalProductAlreadyImportedException.class)
    public ResponseEntity<ApiResponse<Map<String, Long>>> handleAlreadyImported(
            ExternalProductAlreadyImportedException e) {
        ExternalProductErrorCode code = ExternalProductErrorCode.ALREADY_IMPORTED;
        log.warn("[CustomException] {} - {} (productId={})", code.getCode(), e.getMessage(), e.getProductId());
        return ResponseEntity.status(code.getStatus())
                .body(ApiResponse.fail(code, e.getMessage(), Map.of("productId", e.getProductId())));
    }
}
