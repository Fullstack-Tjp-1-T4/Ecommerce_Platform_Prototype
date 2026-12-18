import { apiDelete, apiGet, apiPatch, apiPost, USE_MOCK } from "./client";
import { maxSelectableQuantity, type GroupBuyDetail } from "./products";
import { putInCart, readCart, saveCart, type CartItem } from "../pages/cartStorage";

// 장바구니 API (/api/cart-items, 모두 로그인 필요). 장바구니는 회원별로 서버에 저장됨
// 결제가 끝난 상품은 백엔드가 장바구니에서 뺌 (PaymentService.clearCart)
// 예시 데이터 모드(USE_MOCK)에서는 서버가 없으니 브라우저 저장소(cartStorage)를 장바구니로 씀

// 백엔드 CartItemResponse 기준 (화면에 필요한 필드만)
type CartItemResponse = {
    cartItemId: number;
    groupBuyId: number;
    productName: string;
    thumbnailUrl: string | null;
    itemPrice: number;
    quantity: number;
    perPersonShippingFee: number; // 지금 주문하면 내는 1인당 배송비 (예상값)
    remainingQuantity: number;
    maxPerMember: number;
    purchasable: boolean;         // 모집 중이고 모집 기간 안인지 (남은 수량은 보지 않음)
};

// 화면용 장바구니 한 줄. id = 공동구매 id (주문 생성 때 groupBuyId), cartItemId = 수량 변경·삭제용
export type CartEntry = CartItem & {
    cartItemId: number;
    orderable: boolean; // 지금 주문할 수 있는지 (모집 중 + 남은 수량 있음)
};

// 화면마다 쓰는 장바구니 오류 문구 (나머지 코드는 getErrorMessage 기본 문구)
export const CART_ERRORS: Record<string, string> = {
    CART_001: "이미 장바구니에서 빠진 상품이에요.",
    CART_003: "담은 수량이 남은 수량보다 많아요. 수량을 줄여 주세요.",
    GROUP_BUY_007: "이미 담았거나 결제한 수량을 합치면 1인 최대 수량을 넘어요.",
};

function toEntry(r: CartItemResponse): CartEntry {
    return {
        id: r.groupBuyId,
        cartItemId: r.cartItemId,
        name: r.productName,
        image: r.thumbnailUrl ?? undefined,
        price: r.itemPrice,
        quantity: r.quantity,
        shippingFee: r.perPersonShippingFee,
        maxQuantity: maxSelectableQuantity(r),
        orderable: r.purchasable && r.remainingQuantity > 0,
    };
}

// GET /api/cart-items → 200
export async function fetchCart(signal?: AbortSignal): Promise<CartEntry[]> {
    if (USE_MOCK) return readCart().map((item) => ({ ...item, cartItemId: item.id, orderable: true }));
    const data = await apiGet<{ items: CartItemResponse[] }>("/api/cart-items", {}, signal, { auth: true });
    return data.items.map(toEntry);
}

// POST /api/cart-items → 201. 이미 담긴 공동구매면 수량이 더해짐
// 실패: 400 GROUP_BUY_004 모집 중 아님 · CART_003 남은 수량 초과 / 409 GROUP_BUY_007 1인 최대 초과
export async function addToCart(g: GroupBuyDetail, quantity: number): Promise<void> {
    if (USE_MOCK) {
        const already = readCart().find((item) => item.id === g.groupBuyId)?.quantity ?? 0;
        putInCart(g, Math.min(already + quantity, maxSelectableQuantity(g)));
        return;
    }
    await apiPost<number>("/api/cart-items", { groupBuyId: g.groupBuyId, quantity });
}

// PATCH /api/cart-items/{cartItemId} → 200
export async function updateCartQuantity(cartItemId: number, quantity: number): Promise<void> {
    if (USE_MOCK) {
        saveCart(readCart().map((item) => (item.id === cartItemId ? { ...item, quantity } : item)));
        return;
    }
    await apiPatch<void>(`/api/cart-items/${cartItemId}`, { quantity });
}

// DELETE /api/cart-items/{cartItemId} → 200
export async function deleteCartItem(cartItemId: number): Promise<void> {
    if (USE_MOCK) {
        saveCart(readCart().filter((item) => item.id !== cartItemId));
        return;
    }
    await apiDelete<void>(`/api/cart-items/${cartItemId}`);
}
