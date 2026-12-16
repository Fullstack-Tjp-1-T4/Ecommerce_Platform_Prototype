package com.shop.domain.order.dto;

import com.shop.domain.member.dto.MemberPatterns;
import com.shop.global.customs.CustomsCodes;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;

/** 주문 생성 요청. 배송지는 주문할 때 입력받는다. (12장 C28) */
public record OrderCreateRequest(
        @Schema(description = "주문할 공동구매 목록. 장바구니에서 주문하면 여러 개, 상세 페이지에서 바로 주문하면 1개. "
                + "같은 공동구매는 한 번만 (수량을 합쳐서)")
        @NotEmpty(message = "주문할 공동구매를 1개 이상 보내 주세요.")
        List<@Valid @NotNull(message = "주문 항목이 비어 있습니다.") OrderItemRequest> items,

        @Schema(description = "받는 분 이름", example = "홍길동")
        @NotBlank(message = "받는 분 이름을 입력해 주세요.")
        @Size(max = 30, message = "받는 분 이름은 30자 이하로 입력해 주세요.")
        String receiverName,

        @Schema(description = "받는 분 휴대폰 번호", example = "010-1234-5678")
        @NotBlank(message = "받는 분 전화번호를 입력해 주세요.")
        @Pattern(regexp = MemberPatterns.PHONE, message = MemberPatterns.PHONE_MESSAGE)
        String receiverPhone,

        @Schema(description = "배송 주소", example = "서울특별시 중구 세종대로 110, 101동 101호")
        @NotBlank(message = "배송 주소를 입력해 주세요.")
        @Size(max = 255, message = "배송 주소는 255자 이하로 입력해 주세요.")
        String address,

        @Schema(description = "개인통관고유부호 (P + 숫자 12자리). 앞뒤 공백은 지우고 소문자 p는 대문자로 바꾼 뒤 검사한다. "
                + "빈 값은 입력 안 함. 지금은 선택이고 app.order.customs-code-required=true면 필수(없으면 ORDER_010)",
                example = "P123456789012")
        @Pattern(regexp = CustomsCodes.REGEX, message = CustomsCodes.FORMAT_MESSAGE)
        String customsCode) {

    public OrderCreateRequest {
        customsCode = CustomsCodes.normalize(customsCode);
    }

    /** 개인통관고유부호 없이 주문 (기존 호출용) */
    public OrderCreateRequest(List<OrderItemRequest> items, String receiverName, String receiverPhone, String address) {
        this(items, receiverName, receiverPhone, address, null);
    }

    /** 통관부호 원문이 로그·예외 메시지에 나오지 않게 마스킹 */
    @Override
    public String toString() {
        return "OrderCreateRequest[items=" + items + ", receiverName=" + receiverName + ", receiverPhone=" + receiverPhone
                + ", address=" + address + ", customsCode=" + CustomsCodes.mask(customsCode) + "]";
    }
}
