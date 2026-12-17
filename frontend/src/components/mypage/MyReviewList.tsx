import { useState } from "react";
import { Star } from "lucide-react";
import { ApiError, ERROR_CODE, getErrorMessage } from "../../api/client";
import { deleteReview, formatDate, REVIEW_ERRORS, updateReview } from "../../api/reviews";
import type { MyOrderView } from "./useMyOrders";

// 마이페이지 > 작성한 리뷰 목록 (수정·삭제)
//   수정 PATCH /api/reviews/{reviewId} → 200이면 내용 바꿈
//   삭제 DELETE /api/reviews/{reviewId} → 200이면 "리뷰 쓰기" 상태로 되돌림 (백엔드가 지우므로 다시 쓸 수 있음)
//   404 REVIEW_001(이미 삭제됨) → 삭제된 것으로 처리 / 그 외(401·403 등) → 카드 아래에 안내
// 스타일은 Mypage.css의 my-review- 클래스
type Notice = { kind: "success" | "info"; text: string };

type Props = {
  orders: MyOrderView[]; // 리뷰를 쓴 주문만
  loading?: boolean;     // 참여 내역·내 리뷰를 불러오는 중 (빈 목록 문구 대신 안내)
  onChanged: (orderId: number, req: { rating: number; content: string }) => void;
  onDeleted: (orderId: number) => void;
  onNotice: (notice: Notice | null) => void;
};

const MAX_LENGTH = 1000; // 백엔드 제한

export default function MyReviewList({ orders, loading = false, onChanged, onDeleted, onNotice }: Props) {
  const [editingId, setEditingId] = useState<number | null>(null);
  const [draft, setDraft] = useState({ rating: 0, content: "" });
  const [busyId, setBusyId] = useState<number | null>(null);
  const [cardError, setCardError] = useState<{ id: number; message: string } | null>(null);

  const handleFail = (orderId: number, e: unknown) => {
    if (e instanceof ApiError && e.code === ERROR_CODE.REVIEW_NOT_FOUND) {
      onDeleted(orderId);
      setEditingId(null);
      onNotice({ kind: "info", text: getErrorMessage(e, REVIEW_ERRORS) });
      return;
    }
    setCardError({ id: orderId, message: getErrorMessage(e, REVIEW_ERRORS) });
  };

  const startEdit = (orderId: number, rating: number, content: string) => {
    setEditingId(orderId);
    setDraft({ rating, content });
    setCardError(null);
    onNotice(null);
  };

  const save = async (orderId: number, reviewId: number) => {
    if (busyId !== null) return;
    setBusyId(orderId);
    setCardError(null);
    const req = { rating: draft.rating, content: draft.content.trim() };
    try {
      await updateReview(reviewId, req, "myPage");
      onChanged(orderId, req);
      setEditingId(null);
      onNotice({ kind: "success", text: "리뷰가 수정됐어요." });
    } catch (e) {
      handleFail(orderId, e);
    } finally {
      setBusyId(null);
    }
  };

  const remove = async (orderId: number, reviewId: number) => {
    if (busyId !== null || !window.confirm("리뷰를 삭제할까요?")) return;
    setBusyId(orderId);
    setCardError(null);
    onNotice(null);
    try {
      await deleteReview(reviewId, "myPage");
      onDeleted(orderId);
      onNotice({ kind: "success", text: "리뷰가 삭제됐어요." });
    } catch (e) {
      handleFail(orderId, e);
    } finally {
      setBusyId(null);
    }
  };

  const canSave = draft.rating >= 1 && draft.content.trim().length > 0 && busyId === null;

  if (loading) {
    return (
      <p className="order-empty" role="status">
        작성한 리뷰를 불러오는 중이에요...
      </p>
    );
  }

  return (
    <ul className="my-review-list">
      {orders.map((o) => {
        const r = o.myReview;
        const editing = editingId === o.id;
        const busy = busyId === o.id;
        return (
          <li key={o.id} className="my-review-card">
            <div className="my-review-top">
              <p className="order-name">{o.name}</p>
              <div className="my-review-actions">
                {r && <span className="my-review-date">{formatDate(r.writtenAt)}</span>}
                {r && !editing && (
                  <>
                    <button type="button" className="my-review-btn" disabled={busy} onClick={() => startEdit(o.id, r.rating, r.content)}>
                      수정
                    </button>
                    <button type="button" className="my-review-btn" disabled={busy} onClick={() => remove(o.id, r.reviewId)}>
                      {busy ? "삭제 중..." : "삭제"}
                    </button>
                  </>
                )}
              </div>
            </div>
            {r && editing ? (
              <div className="my-review-edit">
                <div className="my-review-stars">
                  {[1, 2, 3, 4, 5].map((n) => {
                    const on = n <= draft.rating;
                    return (
                      <button key={n} type="button" aria-label={`${n}점`} className="my-review-star-btn" onClick={() => setDraft((d) => ({ ...d, rating: n }))}>
                        <Star size={20} fill={on ? "#f5b301" : "none"} color={on ? "#f5b301" : "#c9c6d6"} />
                      </button>
                    );
                  })}
                </div>
                <textarea
                  className="my-review-textarea"
                  value={draft.content}
                  maxLength={MAX_LENGTH}
                  onChange={(e) => setDraft((d) => ({ ...d, content: e.target.value }))}
                />
                <div className="my-review-edit-bottom">
                  <span className="my-review-date">{draft.content.length} / {MAX_LENGTH}</span>
                  <div className="my-review-actions">
                    <button type="button" className="my-review-btn" disabled={busy} onClick={() => setEditingId(null)}>
                      취소
                    </button>
                    <button type="button" className="my-review-btn primary" disabled={!canSave} onClick={() => save(o.id, r.reviewId)}>
                      {busy ? "저장 중..." : "저장"}
                    </button>
                  </div>
                </div>
              </div>
            ) : r ? (
              <>
                <div className="my-review-stars" aria-label={`별점 ${r.rating}점`}>
                  {[1, 2, 3, 4, 5].map((n) => {
                    const on = n <= r.rating;
                    return <Star key={n} size={14} fill={on ? "#f5b301" : "none"} color={on ? "#f5b301" : "#c9c6d6"} />;
                  })}
                </div>
                {/* 배송비 절감 인증: 서버 savingAmount (상품 상세 리뷰 목록과 같은 값·같은 문구) */}
                {o.savingAmount != null && o.savingAmount > 0 && (
                  <span className="review-saving">배송비 ₩{o.savingAmount.toLocaleString()} 절감 인증</span>
                )}
                <p className="my-review-content">{r.content}</p>
              </>
            ) : (
              <p className="my-review-content muted">이전에 작성한 리뷰예요. 내용 확인과 수정·삭제는 상품 상세에서 할 수 있어요.</p>
            )}
            {cardError?.id === o.id && <p role="alert" className="my-review-error">{cardError.message}</p>}
          </li>
        );
      })}
      {orders.length === 0 && <li className="order-empty">아직 작성한 리뷰가 없어요.</li>}
    </ul>
  );
}
