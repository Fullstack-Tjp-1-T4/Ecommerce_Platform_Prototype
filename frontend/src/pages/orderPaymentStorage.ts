// 새 결제 흐름(/order-summary → 토스 결제창 → /purchase-complete)에서 주고받는 값 (sessionStorage)
// 기존 결제 화면(Payment·PaymentSuccess)의 paymentStorage.ts와 따로 씀 (키가 달라서 서로 섞이지 않음)

export type OrderPaymentItem = {
  id: number;
  name: string;
  price: number;
  quantity: number;
  image?: string;
};

export type PendingOrderPayment = {
  orderId: number;      // 백엔드 주문 id (취소 API용)
  orderNumber: string;  // 토스 orderId
  orderName: string;
  amount: number;       // 백엔드가 정한 결제 금액 (totalPrice)
  methodLabel: string;  // 화면에 보여줄 결제 수단 (토스 페이 / 카드2)
  items: OrderPaymentItem[]; // 구매 완료 화면에 보여줄 상품
};

const KEY = "pendingOrderPayment";

export function savePendingOrderPayment(p: PendingOrderPayment) {
  sessionStorage.setItem(KEY, JSON.stringify(p));
}

export function readPendingOrderPayment(): PendingOrderPayment | null {
  try {
    return JSON.parse(sessionStorage.getItem(KEY) || "null");
  } catch {
    return null;
  }
}

export function clearPendingOrderPayment() {
  sessionStorage.removeItem(KEY);
}
