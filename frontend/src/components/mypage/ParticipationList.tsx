import { Link } from "react-router-dom";
import { Image as ImageIcon } from "lucide-react";
import "./mypage-participation.css";
import { ApiError, ERROR_CODE, getErrorMessage } from "../../api/client";
import { GOAL_REACHED_TEXT, groupBuyDday } from "../../api/products";
import type { MyOrderView, Stage } from "./useMyOrders";

// 마이페이지 > 참여한 공동구매 목록
//   카드 1장 = 주문 상품 1개: 사진 · 진행 상태 · 이름 · 날짜 · 아낀 배송비 · 지금 할 일 버튼 1개
//   모집 중이면 모집 현황(현재/목표 인원 · 마감까지 남은 날)도 보여줌
//   목표 인원을 채웠어도 마감 시각·수량 소진 전까진 OPEN → [목표달성] 뱃지 + "목표 달성! 마감 전까지는 참여 가능"
//   진행 상태·모집 현황은 주문 응답(GET /api/orders/me)의 items[] 값 (useMyOrders의 stage·participantCount·targetCount·endAt)
//   버튼: 배송 완료 → [구매 확정] / 구매 확정 → [리뷰 작성] / 배송중 → [배송 조회]

const badgeColor: Record<Stage | "구매확정", string> = {
  참여중: "blue",
  모집중: "amber",
  목표달성: "green",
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

// 로그인이 필요해서 못 불러온 경우 (토큰 없음·만료·잘못됨)
function isLoginError(error: unknown) {
  return (
    error instanceof ApiError &&
    (error.status === 401 ||
      ([ERROR_CODE.LOGIN_REQUIRED, ERROR_CODE.TOKEN_EXPIRED, ERROR_CODE.TOKEN_INVALID] as string[]).includes(error.code))
  );
}

type Props = {
  orders: MyOrderView[];
  filtered: boolean; // 탭으로 거른 목록인지 (빈 목록 문구가 달라짐)
  loading?: boolean; // 참여 내역 불러오는 중
  error?: unknown;   // 참여 내역을 못 불러온 이유 (없으면 null)
  onRetry?: () => void;
  confirmingOrderId?: number | null; // 구매 확정 요청 중인 주문 id
  onConfirm: (orderId: number) => void;
  onWriteReview: (orderId: number) => void;
  onTrackShipping: () => void;
};

export default function ParticipationList({
  orders,
  filtered,
  loading = false,
  error = null,
  onRetry,
  confirmingOrderId = null,
  onConfirm,
  onWriteReview,
  onTrackShipping,
}: Props) {
  if (loading) {
    return (
      <p className="join-empty" role="status">
        참여 내역을 불러오는 중이에요...
      </p>
    );
  }

  // 주문을 못 불러옴: 로그인 필요 / 그 밖의 오류 (다시 시도)
  if (error) {
    return isLoginError(error) ? (
      <div className="join-empty">
        <p>로그인하면 참여한 공동구매 내역을 볼 수 있어요.</p>
        <Link to="/login" className="order-review-btn">
          로그인
        </Link>
      </div>
    ) : (
      <div className="join-empty" role="alert">
        <p>{getErrorMessage(error)}</p>
        {onRetry && (
          <button type="button" className="order-review-btn" onClick={onRetry}>
            다시 시도
          </button>
        )}
      </div>
    );
  }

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
        const stage = confirmed ? "구매확정" : o.stage;
        const confirming = confirmingOrderId === o.orderId;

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
                {o.date} {confirmed ? "구매 확정" : "참여"}
                {o.savingAmount != null && (
                  <>
                    {" · "}
                    <span className="order-saving">
                      배송비 {o.savingAmount.toLocaleString()}원 {o.savingEstimated ? "예상 절감" : "절약"}
                    </span>
                  </>
                )}
              </p>
              {(stage === "모집중" || stage === "목표달성") && (
                <p className="order-meta">
                  <strong className="join-count">
                    {o.participantCount}/{o.targetCount}명
                  </strong>{" "}
                  · {deadlineText(o.endAt)}
                </p>
              )}
              {stage === "목표달성" && <p className="order-meta join-goal">{GOAL_REACHED_TEXT}</p>}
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
            ) : o.confirmable ? (
              <button
                type="button"
                className="order-review-btn"
                disabled={confirming}
                onClick={() => onConfirm(o.orderId)}
              >
                {confirming ? "확정 중..." : "구매 확정"}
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
