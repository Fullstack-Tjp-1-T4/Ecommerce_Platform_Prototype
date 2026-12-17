import { apiPost } from "./client";

// 주문·결제 API (docs/frontend-payment-guide.md)
// 세 API 모두 로그인 필요 (localStorage "accessToken"이 있으면 client.ts가 자동으로 붙임)

export type OrderStatus = "PENDING" | "PAID" | "CONFIRMED" | "CANCELED" | "FAILED"; // 주문 상태
export type PaymentStatus = "DONE" | "PARTIAL_CANCELED" | "CANCELED";               // 결제 상태

export type OrderCreateRequest = {
    items: { groupBuyId: number; quantity: number }[]; // 같은 groupBuyId는 한 번만 (수량을 합쳐서)
    receiverName: string;
    receiverPhone: string;
    address: string;
    customsCode?: string; // 개인통관고유부호 (P + 숫자 12자리). 선택이라 없으면 보내지 않음
};

export type OrderCreateResponse = {
    orderId: number;     // 주문 상세·취소 API 경로용
    orderNumber: string; // 토스 결제창 orderId, 결제 승인 요청 orderId
    orderName: string;   // 토스 결제창 orderName
    totalPrice: number;  // 토스 결제창 금액 (금액은 백엔드가 정함)
    status: OrderStatus; // 생성 직후 "PENDING"
};

export type PaymentConfirmRequest = {
    paymentKey: string;
    orderId: string; // 주문 번호(orderNumber)
    amount: number;
};

export type PaymentConfirmResponse = {
    orderId: number;
    orderNumber: string;
    orderStatus: OrderStatus;     // 승인 직후 "PAID"
    amount: number;
    method: string;
    paymentStatus: PaymentStatus; // 승인 직후 "DONE"
    approvedAt: string;
};

// ① 주문 생성
export const createOrder = (body: OrderCreateRequest) => apiPost<OrderCreateResponse>("/api/orders", body);

// ③ 결제 승인 (토스 successUrl로 돌아온 paymentKey·orderId·amount를 그대로 보냄). 같은 요청을 다시 보내도 안전함
export const confirmPayment = (body: PaymentConfirmRequest) => apiPost<PaymentConfirmResponse>("/api/payments/confirm", body);
