import { apiGet, apiPost } from "./client";
import { toPage, type GroupBuyStatus, type Page } from "./products";
import type { OrderStatus } from "./orders";

// 마이페이지 참여 내역용 주문 API: 내 주문 목록 조회 + 주문 상세(배송 조회의 통관부호) + 구매 확정
// 주문 생성·결제·취소는 주문 담당 쪽(orders.ts, 주문 화면)에서 함

// 백엔드 OrderItemResponse 기준
export type OrderItem = {
    orderItemId: number; // 리뷰 작성 때 orderItemId로 보냄
    groupBuyId: number;
    productId: number;
    productName: string;
    thumbnailUrl: string | null;
    quantity: number;
    itemPrice: number;
    shippingFee: number;          // 주문 당시 1인 배송비
    amount: number;
    shippingRefundAmount: number; // 확정 배송비보다 더 낸 만큼 환불한 금액 (환불 전이면 0)
    status: "ORDERED" | "CANCELED";
    groupBuyStatus: GroupBuyStatus;
    shippingStatus: "NONE" | "READY" | "SHIPPING" | "DELIVERED";
    deliveredAt: string | null;
    participantCount: number;     // 공동구매 지금 참여 인원
    targetCount: number;          // 공동구매 목표 인원
    endAt: string;                // 공동구매 모집 마감 시각
    soloShippingFee: number;      // 혼자 살 때 배송비
    // 배송비 절감액 (서버 계산, 리뷰의 savingAmount와 같은 값)
    //   모집 중(OPEN)이면 지금 낸 배송비 기준 예상값, 목표 달성 마감 후엔 확정 배송비 기준 (환불 전후 같음)
    //   취소·실패면 null
    savingAmount: number | null;
};

// 백엔드 OrderSummaryResponse 기준
export type OrderSummary = {
    orderId: number;
    orderNumber: string;
    orderName: string;
    status: OrderStatus;
    totalPrice: number;
    itemCount: number;
    thumbnailUrl: string | null;
    orderedAt: string;
    confirmedAt: string | null;
    items: OrderItem[]; // orderItemId 오름차순, 취소된 상품 포함
};

// 백엔드 OrderDetailResponse 기준 (필요한 필드만)
// 목록(OrderSummary)에 없는 개인통관고유부호는 상세에만 있음
export type OrderDetail = {
    orderId: number;
    orderNumber: string;
    orderName: string;
    status: OrderStatus;
    orderedAt: string;
    confirmedAt: string | null;
    maskedCustomsCode: string | null; // 개인통관고유부호 마스킹 값 (원문은 서버가 주지 않음). 미입력·보관 기간 지나 삭제면 null
    items: OrderItem[];
};

// 마이페이지는 참여 내역 전체로 리뷰 작성 여부·누적 절감액을 계산하므로 한 번에 불러옴
export const MY_ORDER_PAGE_SIZE = 100;

// GET /api/orders/me 첫 페이지만 (주문 내역 화면 OrderHistory.tsx가 씀)
export async function fetchMyOrderSummaries(signal?: AbortSignal): Promise<OrderSummary[]> {
    const data = await apiGet<Page<OrderSummary> | OrderSummary[]>(
        "/api/orders/me",
        { page: 0, size: MY_ORDER_PAGE_SIZE, sort: "id,desc" },
        signal,
        { auth: true }
    );
    return toPage(data).content;
}

// GET /api/orders/{orderId} (본인 주문만) → 200 + data: OrderDetailResponse
// 마이페이지 배송 조회는 [조회]를 누른 주문 1건만 불러 개인통관고유부호를 보여줌 / 주문 내역 화면(OrderHistory.tsx)도 씀
// 실패: 401 AUTH_002·003·005 / 403 ORDER_004 본인 주문 아님 / 404 ORDER_001 주문 없음
export async function fetchMyOrderDetail(orderId: number, signal?: AbortSignal): Promise<OrderDetail> {
    return apiGet<OrderDetail>(`/api/orders/${orderId}`, {}, signal, { auth: true });
}

// GET /api/orders/me (로그인) → 200 + data: PageResponse<OrderSummaryResponse>, 최근 주문 순
// 주문마다 items가 들어 있어서 주문 상세·공동구매 상세를 따로 부르지 않음
// 실패: 401 AUTH_002·003·005
// 페이지는 주문 기준. 100건이 넘으면 hasNext가 false가 될 때까지 다음 페이지를 이어서 불러옴
// statuses: 주문 상태로 거르기 (?status=PAID,CONFIRMED). 대문자만 됨(소문자는 400 COMMON_001), 비우면 전체
//   apiGet은 같은 키를 반복해서 붙일 수 없어 쉼표로 이어 보냄 (백엔드에서 status=A&status=B와 같은 결과)
//   totalElements·hasNext도 거른 결과 기준
export async function fetchMyOrders(signal?: AbortSignal, statuses: OrderStatus[] = []): Promise<OrderSummary[]> {
    const all: OrderSummary[] = [];
    for (let page = 0; ; page++) {
        const data = toPage(
            await apiGet<Page<OrderSummary> | OrderSummary[]>(
                "/api/orders/me",
                { page, size: MY_ORDER_PAGE_SIZE, sort: "id,desc", status: statuses.join(",") },
                signal,
                { auth: true }
            )
        );
        all.push(...data.content);
        if (!data.hasNext || data.content.length === 0) return all;
    }
}

// POST /api/orders/{orderId}/confirm (본인 주문만) → 200 + data: OrderDetailResponse (필요한 필드만 씀)
// 주문 단위로 확정됨: 결제 완료(PAID)이고 남은 주문 상품이 모두 배송 완료(DELIVERED)일 때만 가능
// 확정된 주문 상품만 리뷰를 쓸 수 있음. 누르지 않으면 배송 완료 7일 뒤 자동 확정
// 실패: 401 AUTH_002·003·005 / 403 ORDER_004 본인 주문 아님 / 404 ORDER_001 / 409 ORDER_006 확정할 수 없는 상태 (배송 완료 전 · 이미 확정)
export type ConfirmPurchaseResponse = { orderId: number; status: OrderStatus; confirmedAt: string | null };

export async function confirmPurchase(orderId: number): Promise<ConfirmPurchaseResponse> {
    return apiPost<ConfirmPurchaseResponse>(`/api/orders/${orderId}/confirm`, null);
}
