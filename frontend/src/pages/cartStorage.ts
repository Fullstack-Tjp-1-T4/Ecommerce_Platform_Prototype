import { maxSelectableQuantity, type GroupBuyDetail } from "../api/products";
import type { PendingPaymentItem } from "./paymentStorage";

// 공동구매 상세의 [주문하기]로 바로 주문하는 상품 (localStorage, 이 브라우저에만 저장)
//   [주문하기] → 여기에 저장 → 주문 화면(/checkout?groupBuyId=)이 그 상품을 읽음
// ※ 장바구니는 서버에 저장함 → api/cart.ts (예시 데이터 모드에서만 이 저장소를 장바구니로도 씀)
export type CartItem = PendingPaymentItem & {
  id: number;          // 공동구매 id (주문 생성 API의 groupBuyId)
  shippingFee: number; // 담을 때의 1인당 배송비 (수량과 상관없이 한 번, 최종 금액은 백엔드가 정함)
  maxQuantity: number; // 고를 수 있는 최대 수량
};

const CART_KEY = "cartItems";

export function readCart(): CartItem[] {
  try {
    const saved: unknown = JSON.parse(localStorage.getItem(CART_KEY) || "[]");
    return Array.isArray(saved) ? (saved as CartItem[]) : [];
  } catch {
    return [];
  }
}

export function saveCart(items: CartItem[]) {
  try {
    localStorage.setItem(CART_KEY, JSON.stringify(items));
  } catch {
    // 저장소를 못 쓰는 환경이면 담지 않음
  }
}

// 이미 담긴 공동구매면 새 정보와 수량으로 바꿈 (같은 상품이 두 줄이 되지 않게)
export function putInCart(g: GroupBuyDetail, quantity: number) {
  const item: CartItem = {
    id: g.groupBuyId,
    name: g.productName,
    image: g.thumbnailUrl ?? undefined,
    price: g.itemPrice,
    quantity,
    shippingFee: g.perPersonShippingFee,
    maxQuantity: maxSelectableQuantity(g),
  };
  const cart = readCart();
  saveCart(cart.some((c) => c.id === item.id) ? cart.map((c) => (c.id === item.id ? item : c)) : [...cart, item]);
}

// 결제가 끝난 상품을 장바구니에서 뺌
export function removeFromCart(ids: number[]) {
  saveCart(readCart().filter((c) => !ids.includes(c.id)));
}
