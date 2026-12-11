import { useEffect, useState } from "react";
import { fetchMyReviews, formatDate } from "../../api/reviews";

// 마이페이지 참여 내역 + 내 리뷰 상태 (참여 내역·리뷰 목록·리뷰 작성이 같이 씀)
// ※ 참여 내역은 아직 예시 데이터 → 주문 API(GET /api/orders/me, /api/orders/{orderId})가 연결되면 initialOrders 자리를 교체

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
  shippingSolo: number;   // 개별 구매 예상 배송비
  shippingGroup: number;  // 공동구매 실제 배송비
  image: string;
};

// 화면용: 상태 문구와 날짜 (구매확정이면 확정일, 아니면 참여일)
export type MyOrderView = MyOrder & { status: OrderStatus; date: string };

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

export function useMyOrders() {
  const [rawOrders, setOrders] = useState(initialOrders);

  // 내 리뷰 목록으로 "리뷰 작성 완료"와 내용을 맞춤 (주문 상품 id = orderItemId)
  // 목록 API가 없으면(null, 실제 백엔드) 그대로 둠 → 이 화면에서 쓴 리뷰만 기억
  useEffect(() => {
    let cancelled = false;
    fetchMyReviews()
      .then((list) => {
        if (cancelled || !list) return;
        setOrders((prev) =>
          prev.map((o) => {
            const r = list.find((m) => m.orderItemId === o.id);
            return r
              ? { ...o, reviewed: true, myReview: { reviewId: r.reviewId, rating: r.rating, content: r.content, writtenAt: r.createdAt } }
              : { ...o, reviewed: false, myReview: undefined };
          })
        );
      })
      .catch(() => {
        // 목록을 못 불러와도 마이페이지는 그대로 씀 (리뷰 쓰기·409 처리는 그대로 동작)
      });
    return () => {
      cancelled = true;
    };
  }, []);

  const update = (id: number, change: (o: MyOrder) => MyOrder) =>
    setOrders((prev) => prev.map((o) => (o.id === id ? change(o) : o)));

  return {
    orders: rawOrders.map(toView),
    // 리뷰 등록 성공(내용 있음) / 409 이미 작성함(내용 모름)
    markReviewed: (id: number, myReview?: MyOrderReview) => update(id, (o) => ({ ...o, reviewed: true, myReview })),
    // 리뷰 삭제 → 다시 쓸 수 있음
    unmarkReviewed: (id: number) => update(id, (o) => ({ ...o, reviewed: false, myReview: undefined })),
    // 리뷰 수정
    changeReview: (id: number, req: { rating: number; content: string }) =>
      update(id, (o) => (o.myReview ? { ...o, myReview: { ...o.myReview, ...req } } : o)),
  };
}
