// 결제 요청 ~ 결과 페이지 사이에 주고받는 값 (sessionStorage)
// 결제 성공 페이지에서 결제 승인 API에 보낼 값과 화면에 보여줄 값을 꺼내는 데 씀
// (docs/frontend-payment-guide.md 6장: orderId(숫자, 취소용)와 orderNumber(문자열, 토스용)를 둘 다 담음)

// 구매 완료 화면에 보여줄 상품
export type PendingPaymentItem = {
  id: number;
  name: string;
  price: number;
  quantity: number;
  image?: string;
};

export type PendingPayment = {
  orderId: number | null; // 백엔드 주문 id (주문 취소 API용). 백엔드 주문 없이 결제창을 연 경우 null
  orderNumber: string;    // 토스 결제창 orderId = 백엔드 주문 번호
  orderName?: string;     // 토스 결제창 orderName (백엔드 orderName)
  amount: number;         // 최종 결제 금액 (백엔드 totalPrice)
  coupon?: number;        // 쿠폰 할인 금액 (백엔드에는 쿠폰이 없어 기존 결제 화면에서만 씀)
  methodLabel: string;    // 화면에 보여줄 결제수단 이름
  items?: PendingPaymentItem[]; // 주문 요약(/order-summary)에서 결제한 상품
};

const PENDING_KEY = "pendingPayment";
const PURCHASED_KEY = "hasPurchased";

export function savePendingPayment(p: PendingPayment) {
  sessionStorage.setItem(PENDING_KEY, JSON.stringify(p));
}

export function readPendingPayment(): PendingPayment | null {
  try {
    return JSON.parse(sessionStorage.getItem(PENDING_KEY) || "null");
  } catch {
    return null;
  }
}

export function clearPendingPayment() {
  sessionStorage.removeItem(PENDING_KEY);
}

// 구매를 한 번이라도 완료했는지 (HTML 시안에서 헤더 장바구니 → 주문 내역 전환에 쓰던 값)
export function markPurchased() {
  localStorage.setItem(PURCHASED_KEY, "true");
}

export function hasPurchased() {
  return localStorage.getItem(PURCHASED_KEY) === "true";
}

export const won = (n: number) => n.toLocaleString("ko-KR");
