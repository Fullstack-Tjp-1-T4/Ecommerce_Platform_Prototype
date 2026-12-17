import { useEffect, useState } from "react";
import { resolveImageUrl } from "../../api/client";
import { fetchMyOrderDetail, fetchMyOrderSummaries } from "../../api/myOrders";
import { fetchGroupBuyDetail } from "../../api/products";
import { fetchMyReviews, formatDate, MOCK_MY_REVIEWS, type MyReview } from "../../api/reviews";

// 마이페이지 참여 내역 + 내 리뷰 상태 (참여 내역·리뷰 목록·리뷰 작성이 같이 씀)
// 참여 내역: GET /api/orders/me → 주문마다 GET /api/orders/{orderId} (주문 상품 id가 상세에만 있음)
// 내 리뷰: GET /api/reviews/me (size=100) → orderItemId로 참여 내역과 연결

// 백엔드 주문 상태 (OrderStatus enum)
// PENDING 결제 대기 → PAID 결제 완료 → CONFIRMED 구매 확정 / CANCELED 취소·환불 / FAILED 승인 실패
export type OrderApiStatus = "PENDING" | "PAID" | "CONFIRMED" | "CANCELED" | "FAILED";

export type OrderStatus = "참여중" | "구매확정";

// 내가 쓴 리뷰 (reviewId: 수정 PATCH·삭제 DELETE /api/reviews/{reviewId}에 씀)
export type MyOrderReview = { reviewId: number; rating: number; content: string; writtenAt: string };

// 참여 내역 한 줄 = 주문 상품 1개
// 배송 단계는 공동구매 상세(/group-buys/{id}) 화면에 뱃지로 보여줌(누구나), 구매 확정 버튼은 주문 내역 담당
// 리뷰는 구매 확정(CONFIRMED) 주문만 쓸 수 있음 (아니면 백엔드 400 REVIEW_003)
export type MyOrder = {
  id: number;             // 주문 상품 id (리뷰 작성 시 orderItemId로 보냄)
  productId: number;      // 상품 id (리뷰 작성 시 같이 보냄)
  name: string;
  orderStatus: OrderApiStatus;
  confirmedAt: string | null;  // 구매 확정 시각 (확정 전이면 null)
  joinedAt: string;            // 참여 일시
  saving: number;
  reviewed: boolean;
  // 409 REVIEW_002(이미 작성함)로 작성 완료가 된 주문은 내용을 모르므로 없음
  myReview?: MyOrderReview;
  shippingSolo: number;   // 개별 배송비
  shippingGroup: number;  // 공동구매 실제 배송비
  image: string;
  maskedCustomsCode?: string | null; // 개인통관고유부호 (서버가 가려서 준 값, 배송 조회에 표시)
};

// 화면용: 상태 문구와 날짜 (구매확정이면 확정일, 아니면 참여일)
export type MyOrderView = MyOrder & { status: OrderStatus; date: string };

// 예시 주문 (USE_MOCK 또는 VITE_MOCK_MY_REVIEWS=true 일 때만)
const initialOrders: MyOrder[] = [
  { id: 1, productId: 1, name: "해외 한정 키링", orderStatus: "PAID", confirmedAt: null, joinedAt: "2026-11-18T10:00:00", saving: 28500, reviewed: false, shippingSolo: 38000, shippingGroup: 9500, image: "" },
  { id: 2, productId: 2, name: "행사 한정 피규어", orderStatus: "PAID", confirmedAt: null, joinedAt: "2026-11-18T10:00:00", saving: 28500, reviewed: false, shippingSolo: 38000, shippingGroup: 9500, image: "" },
  { id: 3, productId: 1, name: "해외 한정 키링", orderStatus: "CONFIRMED", confirmedAt: "2026-12-02T15:20:00", joinedAt: "2026-11-18T10:00:00", saving: 28500, reviewed: false, shippingSolo: 38000, shippingGroup: 9500, image: "" },
  { id: 4, productId: 2, name: "행사 한정 피규어", orderStatus: "CONFIRMED", confirmedAt: "2026-12-05T11:00:00", joinedAt: "2026-11-18T10:00:00", saving: 28500, reviewed: false, shippingSolo: 38000, shippingGroup: 9500, image: "" },
];

function toView(o: MyOrder): MyOrderView {
  const status: OrderStatus = o.orderStatus === "CONFIRMED" ? "구매확정" : "참여중";
  return { ...o, status, date: formatDate(status === "구매확정" ? o.confirmedAt : o.joinedAt) };
}

// 참여 내역에 보이는 주문: 결제 완료(PAID) · 구매 확정(CONFIRMED)만 (결제 대기·실패·취소는 참여가 아님)
const VISIBLE_ORDER_STATUSES: OrderApiStatus[] = ["PAID", "CONFIRMED"];

// 실제 주문 → 참여 내역 한 줄씩 (주문 상품 1개 = 1줄, 취소된 상품은 뺌)
// 배송비: 실제 낸 1인 배송비 = 주문 당시 배송비 - 환불받은 차액, 개별 배송비는 공동구매 상세의 soloShippingFee
async function loadRealOrders(signal: AbortSignal): Promise<MyOrder[]> {
  const summaries = (await fetchMyOrderSummaries(signal)).filter((s) => VISIBLE_ORDER_STATUSES.includes(s.status));
  const details = await Promise.all(summaries.map((s) => fetchMyOrderDetail(s.orderId, signal)));
  const items = details.flatMap((d) => d.items.filter((i) => i.status === "ORDERED").map((item) => ({ order: d, item })));

  // 개별 배송비는 공동구매마다 한 번만 조회. 못 불러오면 절감액 0으로 보여줌
  const groupBuyIds = [...new Set(items.map(({ item }) => item.groupBuyId))];
  const soloFees = new Map<number, number>();
  const results = await Promise.allSettled(groupBuyIds.map((id) => fetchGroupBuyDetail(id, signal)));
  results.forEach((r, i) => {
    if (r.status === "fulfilled") soloFees.set(groupBuyIds[i], r.value.soloShippingFee);
  });

  return items.map(({ order, item }) => {
    const shippingGroup = Math.max(0, item.shippingFee - item.shippingRefundAmount);
    const shippingSolo = soloFees.get(item.groupBuyId) ?? shippingGroup;
    return {
      id: item.orderItemId,
      productId: item.productId,
      name: item.productName,
      orderStatus: order.status,
      confirmedAt: order.confirmedAt,
      joinedAt: order.orderedAt,
      saving: Math.max(0, shippingSolo - shippingGroup),
      reviewed: false,
      shippingSolo,
      shippingGroup,
      image: resolveImageUrl(item.thumbnailUrl),
      maskedCustomsCode: order.maskedCustomsCode,
    };
  });
}

// 내 리뷰 목록으로 "리뷰 작성 완료"와 내용을 맞춤 (주문 상품 id = orderItemId)
function applyReviews(orders: MyOrder[], reviews: MyReview[]): MyOrder[] {
  return orders.map((o) => {
    const r = reviews.find((m) => m.orderItemId === o.id);
    return r
      ? { ...o, reviewed: true, myReview: { reviewId: r.reviewId, rating: r.rating, content: r.content, writtenAt: r.createdAt } }
      : { ...o, reviewed: false, myReview: undefined };
  });
}

export function useMyOrders() {
  const [rawOrders, setOrders] = useState<MyOrder[]>(MOCK_MY_REVIEWS ? initialOrders : []);
  const [loading, setLoading] = useState(!MOCK_MY_REVIEWS);
  const [error, setError] = useState(false);

  useEffect(() => {
    const controller = new AbortController();
    let cancelled = false;

    // 시연 플래그(VITE_MOCK_MY_REVIEWS)가 켜져 있으면 예시 주문 + 예시 리뷰
    const ordersPromise = MOCK_MY_REVIEWS ? Promise.resolve(initialOrders) : loadRealOrders(controller.signal);
    // 리뷰 목록을 못 불러와도 참여 내역은 보여줌 (리뷰 쓰기·409 처리는 그대로 동작)
    const reviewsPromise = fetchMyReviews(controller.signal).catch(() => null);

    Promise.all([ordersPromise, reviewsPromise])
      .then(([orders, reviews]) => {
        if (cancelled) return;
        setOrders(reviews ? applyReviews(orders, reviews) : orders);
        setError(false);
      })
      .catch(() => {
        if (!cancelled) setError(true);
      })
      .finally(() => {
        if (!cancelled) setLoading(false);
      });

    return () => {
      cancelled = true;
      controller.abort();
    };
  }, []);

  const update = (id: number, change: (o: MyOrder) => MyOrder) =>
    setOrders((prev) => prev.map((o) => (o.id === id ? change(o) : o)));

  return {
    orders: rawOrders.map(toView),
    loading, // 참여 내역 불러오는 중
    error,   // 참여 내역을 못 불러옴 (로그인 만료 등)
    // 리뷰 등록 성공(내용 있음) / 409 이미 작성함(내용 모름)
    markReviewed: (id: number, myReview?: MyOrderReview) => update(id, (o) => ({ ...o, reviewed: true, myReview })),
    // 리뷰 삭제 → 다시 쓸 수 있음
    unmarkReviewed: (id: number) => update(id, (o) => ({ ...o, reviewed: false, myReview: undefined })),
    // 리뷰 수정
    changeReview: (id: number, req: { rating: number; content: string }) =>
      update(id, (o) => (o.myReview ? { ...o, myReview: { ...o.myReview, ...req } } : o)),
  };
}
