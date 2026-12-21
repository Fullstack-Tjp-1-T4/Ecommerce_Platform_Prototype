import { useEffect, useRef, useState } from "react";
import { Image as ImageIcon, Star, X } from "lucide-react";
import { ApiError, ERROR_CODE, getErrorMessage } from "../../api/client";
import {
  checkReviewImage,
  deleteReview,
  deleteReviewImage,
  formatDate,
  REVIEW_ERRORS,
  REVIEW_IMAGE_ACCEPT,
  REVIEW_IMAGE_MAX_COUNT,
  updateReview,
  uploadReviewImages,
  type ReviewImage,
} from "../../api/reviews";
import SafeImage from "../SafeImage";
import type { MyOrderView } from "./useMyOrders";

// 마이페이지 > 작성한 리뷰 목록 (수정·삭제)
//   수정 PATCH /api/reviews/{reviewId} → 200이면 내용 바꿈
//   삭제 DELETE /api/reviews/{reviewId} → 200이면 "리뷰 쓰기" 상태로 되돌림 (백엔드가 지우므로 다시 쓸 수 있음)
//   404 REVIEW_001(이미 삭제됨) → 삭제된 것으로 처리 / 그 외(401·403 등) → 카드 아래에 안내
// 사진 (수정 화면에서 [저장]을 눌러야 서버에 반영, [취소]하면 아무것도 안 바뀜)
//   기존 사진 × → 지울 사진으로 표시 → 저장 때 DELETE /api/reviews/{reviewId}/images/{imageId} (한 장씩)
//   + → 새 사진 추가 → 저장 때 POST /api/reviews/{reviewId}/images (multipart files, 한 번에)
//   리뷰당 5장(남길 사진 + 새 사진), jpg·png·webp, 장당 5MB
//   글은 저장됐는데 사진만 실패하면 → 서버에 반영된 사진까지만 보여 주고 카드 아래에 안내
// 스타일은 Mypage.css의 my-review- 클래스
type Notice = { kind: "success" | "info"; text: string };

type Props = {
  orders: MyOrderView[]; // 리뷰를 쓴 주문만
  loading?: boolean;     // 참여 내역·내 리뷰를 불러오는 중 (빈 목록 문구 대신 안내)
  onChanged: (orderId: number, req: { rating: number; content: string; images?: ReviewImage[] }) => void;
  onDeleted: (orderId: number) => void;
  onNotice: (notice: Notice | null) => void;
};

type NewPhoto = { file: File; url: string }; // url: 미리보기 (blob:)

type Draft = {
  rating: number;
  content: string;
  removedIds: number[];  // 지울 기존 사진
  added: NewPhoto[];     // 새로 올릴 사진
};

const MAX_LENGTH = 1000; // 백엔드 제한
const EMPTY_DRAFT: Draft = { rating: 0, content: "", removedIds: [], added: [] };

export default function MyReviewList({ orders, loading = false, onChanged, onDeleted, onNotice }: Props) {
  const [editingId, setEditingId] = useState<number | null>(null);
  const [draft, setDraft] = useState<Draft>(EMPTY_DRAFT);
  const [photoError, setPhotoError] = useState("");
  const [busyId, setBusyId] = useState<number | null>(null);
  const [cardError, setCardError] = useState<{ id: number; message: string } | null>(null);

  // 새 사진 미리보기 주소는 화면을 떠날 때도 정리
  const addedRef = useRef<NewPhoto[]>([]);
  useEffect(() => {
    addedRef.current = draft.added;
  }, [draft.added]);
  useEffect(() => () => addedRef.current.forEach((p) => URL.revokeObjectURL(p.url)), []);

  const clearDraft = () => {
    draft.added.forEach((p) => URL.revokeObjectURL(p.url));
    setDraft(EMPTY_DRAFT);
    setPhotoError("");
    setEditingId(null);
  };

  const handleFail = (orderId: number, e: unknown) => {
    if (e instanceof ApiError && e.code === ERROR_CODE.REVIEW_NOT_FOUND) {
      onDeleted(orderId);
      clearDraft();
      onNotice({ kind: "info", text: getErrorMessage(e, REVIEW_ERRORS) });
      return;
    }
    setCardError({ id: orderId, message: getErrorMessage(e, REVIEW_ERRORS) });
  };

  const startEdit = (orderId: number, rating: number, content: string) => {
    draft.added.forEach((p) => URL.revokeObjectURL(p.url));
    setEditingId(orderId);
    setDraft({ rating, content, removedIds: [], added: [] });
    setPhotoError("");
    setCardError(null);
    onNotice(null);
  };

  // 새 사진 고르기: 형식·크기가 맞지 않거나 5장을 넘는 사진은 빼고 이유를 보여 줌
  const addPhotos = (files: FileList | null, keptCount: number) => {
    if (!files) return;
    const picked = Array.from(files);
    const valid = picked.filter((f) => !checkReviewImage(f));
    const room = REVIEW_IMAGE_MAX_COUNT - keptCount - draft.added.length;
    const reasons = picked.map(checkReviewImage).filter((m): m is string => !!m);
    if (valid.length > room) reasons.push(`사진은 ${REVIEW_IMAGE_MAX_COUNT}장까지 올릴 수 있어요.`);
    setPhotoError([...new Set(reasons)].join(" "));
    const added = valid.slice(0, Math.max(room, 0)).map((file) => ({ file, url: URL.createObjectURL(file) }));
    setDraft((d) => ({ ...d, added: [...d.added, ...added] }));
  };

  const removeNewPhoto = (url: string) => {
    URL.revokeObjectURL(url);
    setDraft((d) => ({ ...d, added: d.added.filter((p) => p.url !== url) }));
    setPhotoError("");
  };

  const toggleRemoveExisting = (imageId: number) => {
    setDraft((d) => ({
      ...d,
      removedIds: d.removedIds.includes(imageId) ? d.removedIds.filter((id) => id !== imageId) : [...d.removedIds, imageId],
    }));
    setPhotoError("");
  };

  // 저장: 글·별점 수정 → 지울 사진 삭제 → 새 사진 업로드 (사진은 앞 단계가 성공해야 진행)
  const save = async (orderId: number, reviewId: number, currentImages: ReviewImage[]) => {
    if (busyId !== null) return;
    setBusyId(orderId);
    setCardError(null);
    const req = { rating: draft.rating, content: draft.content.trim() };
    try {
      await updateReview(reviewId, req, "myPage");
    } catch (e) {
      handleFail(orderId, e);
      setBusyId(null);
      return;
    }

    // 여기부터는 글이 이미 저장됨 → 사진이 실패해도 서버에 반영된 사진 목록까지는 화면에 맞춤
    let images = currentImages;
    let photoFailed = "";
    try {
      for (const imageId of draft.removedIds) {
        try {
          images = await deleteReviewImage(reviewId, imageId, "myPage");
        } catch (e) {
          // 이미 지워진 사진(REVIEW_005)이면 지워진 것으로 보고 계속
          if (!(e instanceof ApiError && e.code === ERROR_CODE.REVIEW_IMAGE_NOT_FOUND)) throw e;
          images = images.filter((i) => i.imageId !== imageId);
        }
      }
      if (draft.added.length > 0) {
        images = await uploadReviewImages(reviewId, draft.added.map((p) => p.file), "myPage");
      }
    } catch (e) {
      photoFailed = getErrorMessage(e, REVIEW_ERRORS);
    }

    onChanged(orderId, { ...req, images });
    clearDraft();
    setBusyId(null);
    if (photoFailed) {
      setCardError({ id: orderId, message: `글은 수정됐지만 사진을 저장하지 못했어요. (${photoFailed}) 다시 수정해 주세요.` });
    } else {
      onNotice({ kind: "success", text: "리뷰가 수정됐어요." });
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
                {(() => {
                  const kept = r.images.filter((img) => !draft.removedIds.includes(img.imageId));
                  const total = kept.length + draft.added.length;
                  return (
                    <div>
                      <p className="my-review-photo-label">
                        사진 {total} / {REVIEW_IMAGE_MAX_COUNT} <span>jpg·png·webp, 장당 5MB</span>
                      </p>
                      <div className="my-review-photos">
                        {r.images.map((img) => {
                          const removed = draft.removedIds.includes(img.imageId);
                          return (
                            <div key={img.imageId} className={`my-review-photo${removed ? " removed" : ""}`}>
                              <SafeImage
                                src={img.imageUrl}
                                className="my-review-photo-img"
                                fallback={<div className="my-review-photo-img empty"><ImageIcon size={16} /></div>}
                              />
                              <button
                                type="button"
                                className="my-review-photo-x"
                                aria-label={removed ? "사진 삭제 취소" : "사진 삭제"}
                                disabled={busy}
                                onClick={() => toggleRemoveExisting(img.imageId)}
                              >
                                {removed ? "↺" : <X size={12} />}
                              </button>
                            </div>
                          );
                        })}
                        {draft.added.map((p) => (
                          <div key={p.url} className="my-review-photo">
                            <img src={p.url} alt="" className="my-review-photo-img" />
                            <button type="button" className="my-review-photo-x" aria-label="사진 삭제" disabled={busy} onClick={() => removeNewPhoto(p.url)}>
                              <X size={12} />
                            </button>
                          </div>
                        ))}
                        {total < REVIEW_IMAGE_MAX_COUNT && (
                          <label className="my-review-photo-add" aria-label="사진 추가">
                            +
                            <input
                              type="file"
                              accept={REVIEW_IMAGE_ACCEPT}
                              multiple
                              hidden
                              disabled={busy}
                              onChange={(e) => {
                                addPhotos(e.target.files, kept.length);
                                e.target.value = "";
                              }}
                            />
                          </label>
                        )}
                      </div>
                      {draft.removedIds.length > 0 && <p className="my-review-photo-hint">흐리게 표시된 사진은 [저장]하면 지워져요.</p>}
                      {photoError && <p role="alert" className="my-review-error">{photoError}</p>}
                    </div>
                  );
                })()}
                <div className="my-review-edit-bottom">
                  <span className="my-review-date">{draft.content.length} / {MAX_LENGTH}</span>
                  <div className="my-review-actions">
                    <button type="button" className="my-review-btn" disabled={busy} onClick={clearDraft}>
                      취소
                    </button>
                    <button type="button" className="my-review-btn primary" disabled={!canSave} onClick={() => save(o.id, r.reviewId, r.images)}>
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
                {r.images.length > 0 && (
                  <div className="my-review-photos">
                    {r.images.map((img) => (
                      <SafeImage
                        key={img.imageId}
                        src={img.imageUrl}
                        className="my-review-photo-img"
                        fallback={<div className="my-review-photo-img empty"><ImageIcon size={16} /></div>}
                      />
                    ))}
                  </div>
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
