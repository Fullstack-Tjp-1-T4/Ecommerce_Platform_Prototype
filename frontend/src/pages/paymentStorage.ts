// 결제 요청 ~ 결과 페이지 사이에 주고받는 값 (sessionStorage)
// 결제 성공 페이지에서 주문번호와 금액이 요청 때와 같은지 확인하는 데 씀 (금액 위변조 방지)

export type PendingPayment = {
  orderId: string;
  amount: number;      // 최종 결제 금액 (쿠폰 할인 후)
  coupon: number;      // 쿠폰 할인 금액
  methodLabel: string; // 화면에 보여줄 결제수단 이름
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
