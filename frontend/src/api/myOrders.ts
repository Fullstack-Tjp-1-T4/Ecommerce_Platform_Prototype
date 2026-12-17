import { apiGet } from "./client";
import { toPage, type GroupBuyStatus, type Page } from "./products";
import type { OrderStatus } from "./orders";

// 마이페이지 참여 내역용 주문 조회 (읽기 전용)
// 주문 생성·결제·취소·구매 확정은 주문 담당 쪽(orders.ts, 주문 화면)에서 하고, 여기서는 목록·상세만 읽는다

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
};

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
};

// 백엔드 OrderDetailResponse 기준 (참여 내역에 필요한 필드만)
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

// GET /api/orders/me (로그인) → 200 + data: PageResponse<OrderSummaryResponse>, 최근 주문 순
// 실패: 401 AUTH_002·003·005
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
export async function fetchMyOrderDetail(orderId: number, signal?: AbortSignal): Promise<OrderDetail> {
    return apiGet<OrderDetail>(`/api/orders/${orderId}`, {}, signal, { auth: true });
}
