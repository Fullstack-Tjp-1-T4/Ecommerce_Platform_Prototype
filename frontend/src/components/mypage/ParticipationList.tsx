import { Link } from "react-router-dom";
import { Image as ImageIcon } from "lucide-react";
import "./mypage-participation.css";
import { groupBuyDday } from "../../api/products";
import type { MyOrderView } from "./useMyOrders";

// 마이페이지 > 참여한 공동구매 목록
//   카드 1장 = 주문 상품 1개: 사진 · 진행 상태 · 이름 · 날짜 · 아낀 배송비 · 지금 할 일 버튼 1개
//   모집 중이면 모집 현황(현재/목표 인원 · 마감까지 남은 날)도 보여줌
// ※ 진행 상태는 아직 예시 데이터(mockProgress) → 주문 API가 연결되면
//    주문 상세의 groupBuyStatus·shippingStatus로 교체

type Stage = "모집중" | "공구 성사" | "배송중" | "배송완료";
type Recruit = { current: number; target: number; endAt: string };
type Progress = { stage: Stage; recruit?: Recruit };

// 주문 상품 id → 진행 상태 (구매 확정한 주문은 orderStatus로 알 수 있어서 없음)
const mockProgress: Record<number, Progress> = {
  1: { stage: "배송중" },
  2: { stage: "모집중", recruit: { current: 9, target: 30, endAt: "2026-12-20T23:59:59" } },
};

const badgeColor: Record<Stage | "구매확정" | "참여중", string> = {
  참여중: "blue",
  모집중: "amber",
  "공구 성사": "blue",
  배송중: "blue",
  배송완료: "green",
  구매확정: "green",
};

const placeholderColors = ["#fdf1c7", "#BBD8EB"];

function deadlineText(endAt: string) {
  if (new Date(endAt).getTime() <= Date.now()) return "모집 마감";
  const days = groupBuyDday(endAt);
  return days <= 0 ? "오늘 마감" : `마감 ${days}일 전`;
}

type Props = {
  orders: MyOrderView[];
  filtered: boolean; // 탭으로 거른 목록인지 (빈 목록 문구가 달라짐)
  onWriteReview: (orderId: number) => void;
  onTrackShipping: () => void;
};

export default function ParticipationList({ orders, filtered, onWriteReview, onTrackShipping }: Props) {
  if (orders.length === 0) {
    if (filtered) return <p className="order-empty">해당하는 내역이 없어요.</p>;
    return (
      <div className="join-empty">
        <p>아직 참여한 공동구매가 없어요.</p>
        <Link to="/products" className="order-review-btn">
          공동구매 둘러보기
        </Link>
      </div>
    );
  }

  return (
    <ul className="order-list">
      {orders.map((o, i) => {
        const confirmed = o.status === "구매확정";
        const progress = confirmed ? undefined : mockProgress[o.id];
        const stage = confirmed ? "구매확정" : (progress?.stage ?? "참여중");
        const recruit = stage === "모집중" ? progress?.recruit : undefined;

        return (
          <li key={o.id} className="order-card">
            {o.image ? (
              <img src={o.image} alt="" className="order-photo" />
            ) : (
              <div
                className="order-photo empty"
                style={{ backgroundColor: placeholderColors[i % placeholderColors.length] }}
              >
                <ImageIcon size={20} />
              </div>
            )}

            <div className="order-info">
              <span className={`order-badge ${badgeColor[stage]}`}>{stage}</span>
              <Link to={`/products/${o.productId}`} className="order-name join-name">
                {o.name}
              </Link>
              <p className="order-meta">
                {o.date} {confirmed ? "구매 확정" : "참여"} ·{" "}
                <span className="order-saving">배송비 {o.saving.toLocaleString()}원 절약</span>
              </p>
              {recruit && (
                <p className="order-meta">
                  <strong className="join-count">
                    {recruit.current}/{recruit.target}명
                  </strong>{" "}
                  · {deadlineText(recruit.endAt)}
                </p>
              )}
            </div>

            {confirmed ? (
              <button
                type="button"
                className={`order-review-btn ${o.reviewed ? "done" : ""}`}
                disabled={o.reviewed}
                onClick={() => onWriteReview(o.id)}
              >
                {o.reviewed ? "작성 완료" : "리뷰 작성"}
              </button>
            ) : stage === "배송중" || stage === "배송완료" ? (
              <button type="button" className="order-review-btn" onClick={onTrackShipping}>
                배송 조회
              </button>
            ) : null}
          </li>
        );
      })}
    </ul>
  );
}
