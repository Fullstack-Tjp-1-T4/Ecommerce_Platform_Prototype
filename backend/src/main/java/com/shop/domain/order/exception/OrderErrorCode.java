package com.shop.domain.order.exception;

import com.shop.global.exception.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

/**
 * 주문(ORDER) 에러 코드 (설계서 8장).
 * ORDER_006은 설계서에 (안)으로 올라 있는 코드이고,
 * ORDER_007(배송 단계, 12장 C31)·ORDER_008(진행 중 주문이 있어 탈퇴 불가)은 이번에 새로 붙인 (안)이다.
 * ORDER_009(결제 승인 때 인원 구간 배송비가 주문 때보다 올라감)는 인원 구간별 배송비로 추가한 (안)이다.
 * ORDER_010(개인통관고유부호 미입력)은 app.order.customs-code-required=true일 때만 나온다.
 * ORDER_011·ORDER_012는 관리자 운송장 등록(2차)에서 추가한 (안)이다.
 */
@Getter
@RequiredArgsConstructor
public enum OrderErrorCode implements ErrorCode {

    ORDER_NOT_FOUND(HttpStatus.NOT_FOUND, "ORDER_001", "주문을 찾을 수 없습니다."),
    QUANTITY_EXCEEDED(HttpStatus.CONFLICT, "ORDER_002", "남은 수량이 부족합니다."),
    NOT_ORDER_OWNER(HttpStatus.FORBIDDEN, "ORDER_004", "본인의 주문이 아닙니다."),
    NOT_CANCELABLE(HttpStatus.CONFLICT, "ORDER_005",
            "취소할 수 없는 상태의 주문입니다. (결제 완료 주문은 공동구매 마감 전까지만 취소 가능)"),
    NOT_CONFIRMABLE(HttpStatus.CONFLICT, "ORDER_006", "구매 확정할 수 없는 상태의 주문입니다. (배송 완료 전 · 이미 확정)"),
    SHIPPING_STATUS_NOT_CHANGEABLE(HttpStatus.CONFLICT, "ORDER_007",
            "배송 단계를 바꿀 수 없습니다. (목표 달성한 공동구매만, 바로 다음 단계로만 변경 가능)"),
    ORDER_IN_PROGRESS(HttpStatus.CONFLICT, "ORDER_008", "진행 중인 주문(결제 완료 후 구매 확정 전)이 있어 탈퇴할 수 없습니다."),
    SHIPPING_FEE_CHANGED(HttpStatus.CONFLICT, "ORDER_009",
            "참여 인원이 바뀌어 배송비가 달라졌습니다. 다시 주문해 주세요."),
    CUSTOMS_CODE_REQUIRED(HttpStatus.BAD_REQUEST, "ORDER_010", "개인통관고유부호를 입력해 주세요."),
    /** 운송장 등록·삭제: 목표 달성 + 배송 준비(READY) 이상인 공동구매의, 결제 완료·구매 확정 주문의 취소되지 않은 상품만 */
    TRACKING_NOT_REGISTRABLE(HttpStatus.CONFLICT, "ORDER_011",
            "운송장을 등록할 수 없는 상태입니다. (목표 달성·배송 준비 이후, 결제 완료·구매 확정 주문의 취소되지 않은 상품만)"),
    /** 없는 주문 상품이거나 다른 공동구매의 주문 상품 (공동구매를 넘나들어 고치지 못하게 같은 404로 답한다) */
    ORDER_ITEM_NOT_FOUND(HttpStatus.NOT_FOUND, "ORDER_012", "주문 상품을 찾을 수 없습니다.");

    private final HttpStatus status;
    private final String code;
    private final String message;
}
