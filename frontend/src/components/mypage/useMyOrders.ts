import { useEffect, useState } from "react";
import { isAbortError, resolveImageUrl } from "../../api/client";
import { confirmPurchase, fetchMyOrders, type OrderItem } from "../../api/myOrders";
import { isGoalReachedOpen, type GroupBuyStatus } from "../../api/products";
import { fetchMyReviews, formatDate, MOCK_MY_REVIEWS, type MyReview, type ReviewImage } from "../../api/reviews";

// 마이페이지 참여 내역 + 내 리뷰 상태 (참여 내역·리뷰 목록·리뷰 작성이 같이 씀)
// 참여 내역: GET /api/orders/me?size=100 한 번 (주문마다 items에 주문 상품·공동구매 정보·절감액이 들어 있음)
// 내 리뷰: GET /api/reviews/me (size=100) → orderItemId로 참여 내역과 연결
// 구매 확정: POST /api/orders/{orderId}/confirm → 같은 주문의 상품이 모두 확정되고 리뷰 작성이 열림

// 백엔드 주문 상태 (OrderStatus enum)
// PENDING 결제 대기 → PAID 결제 완료 → CONFIRMED 구매 확정 / CANCELED 취소·환불 / FAILED 승인 실패
export type OrderApiStatus = "PENDING" | "PAID" | "CONFIRMED" | "CANCELED" | "FAILED";

export type OrderStatus = "참여중" | "구매확정";

// 참여 내역 카드의 진행 단계 (구매 확정 전)
//   OPEN → 모집중 (목표 인원을 채웠으면 목표달성), SUCCESS·NONE → 공구 성사, READY·SHIPPING → 배송중, DELIVERED → 배송완료
//   목표달성: 아직 OPEN이라 마감 시각·수량 소진 전까지 다른 사람이 계속 참여할 수 있음
export type Stage = "참여중" | "모집중" | "목표달성" | "공구 성사" | "배송중" | "배송완료";

// 내가 쓴 리뷰 (reviewId: 수정 PATCH·삭제 DELETE /api/reviews/{reviewId}에 씀)
// images: 리뷰 사진 (imageId는 사진 삭제 DELETE /api/reviews/{reviewId}/images/{imageId}에 씀)
export type MyOrderReview = { reviewId: number; rating: number; content: string; writtenAt: string; images: ReviewImage[] };

// 참여 내역 한 줄 = 주문 상품 1개
// 리뷰는 구매 확정(CONFIRMED) 주문만 쓸 수 있음 (아니면 백엔드 400 REVIEW_003)
export type MyOrder = {
  id: number;             // 주문 상품 id (리뷰 작성 시 orderItemId로 보냄)
  orderId: number;        // 주문 id (구매 확정은 주문 단위)
  productId: number;      // 상품 id (리뷰 작성 시 같이 보냄)
  name: string;
  orderStatus: OrderApiStatus;
  confirmedAt: string | null;  // 구매 확정 시각 (확정 전이면 null)
  joinedAt: string;            // 참여 일시
  saving: number;              // 배송비 절감액 (서버 savingAmount, null이면 0 → 합계·표시용)
  savingAmount: number | null; // 서버 값 그대로 (취소·실패면 null → 표시하지 않음)
  savingEstimated: boolean;    // 모집 중(OPEN)이라 예상값 → 화면에 "예상 절감"으로 표시
  reviewed: boolean;
  // 409 REVIEW_002(이미 작성함)로 작성 완료가 된 주문은 내용을 모르므로 없음
  myReview?: MyOrderReview;
  shippingSolo: number;   // 개별 배송비
  shippingGroup: number;  // 공동구매 실제 배송비
  image: string;
  // 공동구매 모집 현황·배송 단계
  groupBuyId: number;
  groupBuyStatus: GroupBuyStatus;
  shippingStatus: OrderItem["shippingStatus"];
  participantCount: number;
  targetCount: number;
  endAt: string;
  // 지금 [구매 확정]을 누를 수 있는지: 결제 완료이고 같은 주문의 남은 상품이 모두 배송 완료 (백엔드 isConfirmable과 같은 조건)
  confirmable: boolean;
};

// 화면용: 상태 문구·날짜·진행 단계 (구매확정이면 확정일, 아니면 참여일)
export type MyOrderView = MyOrder & { status: OrderStatus; date: string; stage: Stage };

function stageOf(o: MyOrder): Stage {
  if (o.groupBuyStatus === "OPEN") {
    const g = { status: o.groupBuyStatus, endAt: o.endAt, participantCount: o.participantCount, targetCount: o.targetCount };
    return isGoalReachedOpen(g) ? "목표달성" : "모집중";
  }
  if (o.groupBuyStatus !== "SUCCESS") return "참여중";
  if (o.shippingStatus === "DELIVERED") return "배송완료";
  if (o.shippingStatus === "READY" || o.shippingStatus === "SHIPPING") return "배송중";
  return "공구 성사";
}

function toView(o: MyOrder): MyOrderView {
  const status: OrderStatus = o.orderStatus === "CONFIRMED" ? "구매확정" : "참여중";
  return { ...o, status, stage: stageOf(o), date: formatDate(status === "구매확정" ? o.confirmedAt : o.joinedAt) };
}

// 예시 주문 (USE_MOCK 또는 VITE_MOCK_MY_REVIEWS=true 일 때만). 예시 리뷰 1번이 주문 상품 3번을 가리킴
const mockBase = {
  productId: 1, name: "해외 한정 키링", joinedAt: "2026-11-18T10:00:00", saving: 28500, savingAmount: 28500, savingEstimated: false,
  reviewed: false, shippingSolo: 38000, shippingGroup: 9500, image: "", groupBuyId: 1, groupBuyStatus: "SUCCESS" as const,
  participantCount: 30, targetCount: 30, endAt: "2026-12-01T23:59:59", confirmable: false,
};
const initialOrders: MyOrder[] = [
  { ...mockBase, id: 1, orderId: 1, orderStatus: "PAID", confirmedAt: null, shippingStatus: "DELIVERED", confirmable: true },
  { ...mockBase, id: 2, orderId: 2, productId: 2, name: "행사 한정 피규어", orderStatus: "PAID", confirmedAt: null,
    groupBuyId: 2, groupBuyStatus: "OPEN", shippingStatus: "NONE", participantCount: 9, endAt: "2026-12-31T23:59:59", savingEstimated: true },
  { ...mockBase, id: 3, orderId: 3, orderStatus: "CONFIRMED", confirmedAt: "2026-12-02T15:20:00", shippingStatus: "DELIVERED" },
  { ...mockBase, id: 4, orderId: 4, productId: 2, name: "행사 한정 피규어", orderStatus: "CONFIRMED", confirmedAt: "2026-12-05T11:00:00",
    groupBuyId: 2, shippingStatus: "DELIVERED" },
];

// 참여 내역에 보이는 주문: 결제 완료(PAID) · 구매 확정(CONFIRMED)만 (결제 대기·실패·취소는 참여가 아님)
const VISIBLE_ORDER_STATUSES: OrderApiStatus[] = ["PAID", "CONFIRMED"];

// 실제 주문 → 참여 내역 한 줄씩 (주문 상품 1개 = 1줄, 취소된 상품은 뺌)
// GET /api/orders/me?status=PAID,CONFIRMED&size=100 → 서버가 상태를 걸러 주므로 화면에서 다시 거르지 않음 (100건 넘으면 다음 페이지까지)
// 절감액은 서버 savingAmount 그대로 씀 (직접 계산하면 배송비 차액 환불 전엔 실제보다 작게 나옴)
// 공동구매 실제 배송비 = 개별 배송비 - 절감액 → 리뷰 작성 화면의 "개별 - 실제 = 절감액"이 항상 맞음
async function loadRealOrders(signal: AbortSignal): Promise<MyOrder[]> {
  const orders = await fetchMyOrders(signal, VISIBLE_ORDER_STATUSES);
  return orders.flatMap((order) => {
    const activeItems = (order.items ?? []).filter((item) => item.status === "ORDERED");
    const confirmable =
      order.status === "PAID" && activeItems.length > 0 && activeItems.every((item) => item.shippingStatus === "DELIVERED");
    return activeItems.map((item) => {
      const savingAmount = item.savingAmount ?? null;
      const shippingSolo = item.soloShippingFee;
      const shippingGroup =
        savingAmount != null ? shippingSolo - savingAmount : Math.max(0, item.shippingFee - item.shippingRefundAmount);
      return {
        id: item.orderItemId,
        orderId: order.orderId,
        productId: item.productId,
        name: item.productName,
        orderStatus: order.status,
        confirmedAt: order.confirmedAt,
        joinedAt: order.orderedAt,
        saving: savingAmount ?? 0,
        savingAmount,
        savingEstimated: item.groupBuyStatus === "OPEN",
        reviewed: false,
        shippingSolo,
        shippingGroup,
        image: resolveImageUrl(item.thumbnailUrl),
        groupBuyId: item.groupBuyId,
        groupBuyStatus: item.groupBuyStatus,
        shippingStatus: item.shippingStatus,
        participantCount: item.participantCount,
        targetCount: item.targetCount,
        endAt: item.endAt,
        confirmable,
      };
    });
  });
}

// 내 리뷰 목록으로 "리뷰 작성 완료"와 내용을 맞춤 (주문 상품 id = orderItemId)
function applyReviews(orders: MyOrder[], reviews: MyReview[]): MyOrder[] {
  return orders.map((o) => {
    const r = reviews.find((m) => m.orderItemId === o.id);
    return r
      ? { ...o, reviewed: true, myReview: { reviewId: r.reviewId, rating: r.rating, content: r.content, writtenAt: r.createdAt, images: r.images ?? [] } }
      : { ...o, reviewed: false, myReview: undefined };
  });
}

export function useMyOrders() {
  const [rawOrders, setOrders] = useState<MyOrder[]>(MOCK_MY_REVIEWS ? initialOrders : []);
  const [loading, setLoading] = useState(!MOCK_MY_REVIEWS);
  const [error, setError] = useState<unknown>(null);
  const [reloadKey, setReloadKey] = useState(0);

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
        setError(null);
      })
      .catch((e) => {
        if (!cancelled && !isAbortError(e)) setError(e);
      })
      .finally(() => {
        if (!cancelled) setLoading(false);
      });

    return () => {
      cancelled = true;
      controller.abort();
    };
  }, [reloadKey]);

  const update = (id: number, change: (o: MyOrder) => MyOrder) =>
    setOrders((prev) => prev.map((o) => (o.id === id ? change(o) : o)));

  // 같은 주문의 상품을 모두 구매 확정으로 바꿈
  const markConfirmed = (orderId: number, confirmedAt: string | null) =>
    setOrders((prev) =>
      prev.map((o) =>
        o.orderId === orderId
          ? { ...o, orderStatus: "CONFIRMED", confirmedAt: confirmedAt ?? new Date().toISOString().slice(0, 19), confirmable: false }
          : o
      )
    );

  return {
    orders: rawOrders.map(toView),
    loading, // 참여 내역 불러오는 중
    error,   // 참여 내역을 못 불러온 이유 (getErrorMessage로 문구 만들기). 없으면 null
    // 다시 불러오기
    reload: () => {
      setLoading(true);
      setError(null);
      setReloadKey((k) => k + 1);
    },
    // 구매 확정 (실패하면 ApiError를 던짐 → 화면에서 문구 표시)
    confirmOrder: async (orderId: number) => {
      if (MOCK_MY_REVIEWS) {
        markConfirmed(orderId, null);
        return;
      }
      const res = await confirmPurchase(orderId);
      markConfirmed(orderId, res.confirmedAt);
    },
    // 리뷰 등록 성공(내용 있음) / 409 이미 작성함(내용 모름)
    markReviewed: (id: number, myReview?: MyOrderReview) => update(id, (o) => ({ ...o, reviewed: true, myReview })),
    // 리뷰 삭제 → 다시 쓸 수 있음
    unmarkReviewed: (id: number) => update(id, (o) => ({ ...o, reviewed: false, myReview: undefined })),
    // 리뷰 수정 (images: 사진을 지우거나 올렸으면 서버가 준 최신 목록)
    changeReview: (id: number, req: { rating: number; content: string; images?: ReviewImage[] }) =>
      update(id, (o) =>
        o.myReview
          ? { ...o, myReview: { ...o.myReview, rating: req.rating, content: req.content, images: req.images ?? o.myReview.images } }
          : o
      ),
  };
}
