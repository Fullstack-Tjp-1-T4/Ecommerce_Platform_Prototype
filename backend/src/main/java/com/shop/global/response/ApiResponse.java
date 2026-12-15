package com.shop.global.response;

import com.fasterxml.jackson.annotation.JsonPropertyOrder;
import com.shop.global.exception.ErrorCode;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 모든 API의 공통 응답 형식.
 * <pre>
 * 성공: { "success": true,  "code": "200",        "message": "요청 성공",             "data": {...} }
 * 실패: { "success": false, "code": "MEMBER_001", "message": "이미 가입된 이메일입니다.", "data": null }
 * </pre>
 * 컨트롤러에서는 {@code ApiResponse<T>}를 바로 반환해도 되고,
 * 상태 코드를 바꿔야 하면 {@code ResponseEntity<ApiResponse<T>>}로 감싸서 반환한다.
 */
@Getter
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@JsonPropertyOrder({"success", "code", "message", "data"})
public class ApiResponse<T> {

    private static final String SUCCESS_CODE = "200";
    private static final String SUCCESS_MESSAGE = "요청 성공";

    private final boolean success;
    private final String code;
    private final String message;
    private final T data;

    public static <T> ApiResponse<T> success(T data) {
        return new ApiResponse<>(true, SUCCESS_CODE, SUCCESS_MESSAGE, data);
    }

    public static ApiResponse<Void> success() {
        return new ApiResponse<>(true, SUCCESS_CODE, SUCCESS_MESSAGE, null);
    }

    public static ApiResponse<Void> fail(ErrorCode errorCode) {
        return new ApiResponse<>(false, errorCode.getCode(), errorCode.getMessage(), null);
    }

    /** 에러 코드는 그대로 두고 메시지만 바꿀 때 (예: 검증 실패 필드 안내) */
    public static ApiResponse<Void> fail(ErrorCode errorCode, String message) {
        return new ApiResponse<>(false, errorCode.getCode(), message, null);
    }

    /** 실패 응답에 다음 동작에 필요한 값을 같이 줄 때 (예: 이미 가져온 외부 상품의 기존 productId) */
    public static <T> ApiResponse<T> fail(ErrorCode errorCode, String message, T data) {
        return new ApiResponse<>(false, errorCode.getCode(), message, data);
    }
}
