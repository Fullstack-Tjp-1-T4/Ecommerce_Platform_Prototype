import { useEffect, useState } from "react";
import { Image as ImageIcon, X } from "lucide-react";
import { ApiError, ERROR_CODE, getErrorMessage, getMyMemberId, isAbortError } from "../api/client";
import SafeImage from "./SafeImage";
import { deleteReview, fetchReviews, formatDate, REVIEW_ERRORS, updateReview, type ReviewItem } from "../api/reviews";

// 상품 상세의 "실제 구매자 리뷰" 목록 (PC·모바일 공통)
//   목록: GET /api/products/{id}/reviews — 비회원도 볼 수 있음, 최신순, 200이면 정상
//   수정: PATCH /api/reviews/{id} — 본인 리뷰만, 200이면 수정 완료
//   삭제: DELETE /api/reviews/{id} — 본인 리뷰만, 200이면 삭제 완료
// 상품이 바뀌면 처음부터 다시 불러오도록 부모에서 key={productId} 로 써야 함
type ReviewListProps = {
    productId: number;
    titleClassName: string; // 제목 스타일 (PC: detail-section-title, 모바일: m-detail-title)
    photoClassName: string; // 리뷰 사진 스타일 (PC: review-photo, 모바일: m-review-photo)
};

const MAX_LENGTH = 1000; // 백엔드 제한

export default function ReviewList({ productId, titleClassName, photoClassName }: ReviewListProps) {
    const [reviews, setReviews] = useState<ReviewItem[]>([]);
    const [total, setTotal] = useState(0);
    const [page, setPage] = useState(0);
    const [hasNext, setHasNext] = useState(false);
    const [loading, setLoading] = useState(true);
    const [loadingMore, setLoadingMore] = useState(false);
    const [error, setError] = useState<unknown>(null);

    // 수정·삭제
    const myId = getMyMemberId();
    const [editingId, setEditingId] = useState<number | null>(null);
    const [draft, setDraft] = useState({ rating: 0, content: "" });
    const [busyId, setBusyId] = useState<number | null>(null); // 요청 중인 리뷰
    const [rowError, setRowError] = useState<{ id: number; message: string } | null>(null);
    const [notice, setNotice] = useState("");

    // 첫 페이지
    useEffect(() => {
        const controller = new AbortController();
        fetchReviews(productId, 0, controller.signal)
            .then((data) => {
                setReviews(data.content);
                setTotal(data.totalElements);
                setPage(data.page);
                setHasNext(data.hasNext);
                setLoading(false);
            })
            .catch((e: unknown) => {
                if (isAbortError(e)) return;
                setError(e); // 404 PRODUCT_001 → "상품을 찾을 수 없어요."
                setLoading(false);
            });
        return () => controller.abort();
    }, [productId]);

    // 다음 페이지 (리뷰 더보기)
    const loadMore = async () => {
        if (loadingMore) return;
        setLoadingMore(true);
        try {
            const data = await fetchReviews(productId, page + 1);
            // 그 사이 새 리뷰가 생겨 밀려온 항목은 중복으로 넣지 않음
            setReviews((prev) => [...prev, ...data.content.filter((r) => !prev.some((p) => p.reviewId === r.reviewId))]);
            setTotal(data.totalElements);
            setPage(data.page);
            setHasNext(data.hasNext);
        } catch (e) {
            setNotice(getErrorMessage(e, REVIEW_ERRORS));
        } finally {
            setLoadingMore(false);
        }
    };

    const removeFromList = (reviewId: number) => {
        setReviews((prev) => prev.filter((r) => r.reviewId !== reviewId));
        setTotal((n) => Math.max(n - 1, 0));
    };

    // 실패 처리: 404 REVIEW_001(이미 삭제됨)이면 목록에서 빼고, 그 외에는 해당 리뷰 아래에 안내
    const handleFail = (reviewId: number, e: unknown) => {
        if (e instanceof ApiError && e.code === ERROR_CODE.REVIEW_NOT_FOUND) {
            removeFromList(reviewId);
            setEditingId(null);
            setNotice(getErrorMessage(e, REVIEW_ERRORS));
            return;
        }
        setRowError({ id: reviewId, message: getErrorMessage(e, REVIEW_ERRORS) });
    };

    const startEdit = (r: ReviewItem) => {
        setEditingId(r.reviewId);
        setDraft({ rating: r.rating, content: r.content });
        setRowError(null);
        setNotice("");
    };

    const saveEdit = async (reviewId: number) => {
        if (busyId !== null) return;
        setBusyId(reviewId);
        setRowError(null);
        const req = { rating: draft.rating, content: draft.content.trim() };
        try {
            const updated = await updateReview(reviewId, req);
            // 200 → 수정 완료
            setReviews((prev) => prev.map((r) => (r.reviewId === reviewId ? (updated ?? { ...r, ...req }) : r)));
            setEditingId(null);
            setNotice("리뷰가 수정됐어요.");
        } catch (e) {
            handleFail(reviewId, e);
        } finally {
            setBusyId(null);
        }
    };

    const remove = async (reviewId: number) => {
        if (busyId !== null || !window.confirm("리뷰를 삭제할까요?")) return;
        setBusyId(reviewId);
        setRowError(null);
        setNotice("");
        try {
            await deleteReview(reviewId);
            // 200 → 삭제 완료
            removeFromList(reviewId);
            setNotice("리뷰가 삭제됐어요.");
        } catch (e) {
            handleFail(reviewId, e);
        } finally {
            setBusyId(null);
        }
    };

    const canSave = draft.rating >= 1 && draft.content.trim().length > 0 && busyId === null;
    const smallBtn = "px-2.5 py-1 text-xs rounded-md border border-[#DCE6F0] bg-white cursor-pointer disabled:opacity-50 disabled:cursor-not-allowed";

    return (
        <section className={titleClassName === "detail-section-title" ? "detail-section" : undefined}>
            <h2 className={titleClassName}>실제 구매자 리뷰 ({total})</h2>

            {notice && (
                <div role="status" className="flex items-center justify-between gap-2 my-3 px-4 py-2.5 rounded-lg text-sm bg-[#f7f5ff] border border-[#DCE6F0] text-[#4b4567]">
                    <span>{notice}</span>
                    <button type="button" aria-label="안내 닫기" className="cursor-pointer" onClick={() => setNotice("")}>
                        <X size={14} />
                    </button>
                </div>
            )}

            <ul className="review-list">
                {reviews.map((r) => {
                    const mine = myId !== null && r.memberId === myId;
                    const editing = editingId === r.reviewId;
                    const busy = busyId === r.reviewId;
                    const rating = Math.round(r.rating);
                    const edited = r.updatedAt && r.updatedAt !== r.createdAt;
                    return (
                        <li key={r.reviewId} className="review">
                            <div className="review-head">
                                <span className="review-avatar" style={{ backgroundColor: "gray" }} />
                                <div className="flex-1 min-w-0">
                                    <p className="review-nickname">{r.nickname}</p>
                                    <p className="review-meta">
                                        <span className="review-stars">{"★".repeat(rating)}{"☆".repeat(5 - rating)}</span>{" "}
                                        {formatDate(r.createdAt)}
                                        {edited && " (수정됨)"}
                                    </p>
                                </div>
                                {mine && !editing && (
                                    <div className="flex gap-1.5">
                                        <button type="button" className={smallBtn} disabled={busy} onClick={() => startEdit(r)}>
                                            수정
                                        </button>
                                        <button type="button" className={smallBtn} disabled={busy} onClick={() => remove(r.reviewId)}>
                                            {busy ? "삭제 중..." : "삭제"}
                                        </button>
                                    </div>
                                )}
                            </div>

                            {r.savingAmount != null && r.savingAmount > 0 && (
                                <span className="review-saving">배송비 ₩{r.savingAmount.toLocaleString()} 절감 인증</span>
                            )}
                            {r.imageUrls && r.imageUrls.length > 0 && (
                                <div className="review-photos">
                                    {r.imageUrls.map((src, i) => (
                                        <SafeImage
                                            key={i}
                                            src={src}
                                            className={`${photoClassName} photo-img`}
                                            fallback={
                                                <div className={`${photoClassName} photo-empty`} style={{ backgroundColor: "gray" }}>
                                                    <ImageIcon size={18} />
                                                </div>
                                            }
                                        />
                                    ))}
                                </div>
                            )}

                            {editing ? (
                                <div className="flex flex-col gap-2 mt-2">
                                    <div className="flex gap-1">
                                        {[1, 2, 3, 4, 5].map((n) => (
                                            <button
                                                key={n}
                                                type="button"
                                                aria-label={`${n}점`}
                                                className={`text-2xl leading-none cursor-pointer ${n <= draft.rating ? "text-[#d97706]" : "text-[#BBD8EB]"}`}
                                                onClick={() => setDraft((d) => ({ ...d, rating: n }))}
                                            >
                                                ★
                                            </button>
                                        ))}
                                    </div>
                                    <textarea
                                        className="h-[100px] p-3 text-sm rounded-lg bg-[#f7f5ff] border border-[#DCE6F0] outline-none resize-none focus:border-[#1E4C9A]"
                                        value={draft.content}
                                        maxLength={MAX_LENGTH}
                                        onChange={(e) => setDraft((d) => ({ ...d, content: e.target.value }))}
                                    />
                                    <div className="flex items-center justify-between">
                                        <span className="text-[11px] text-[#6b6880]">{draft.content.length} / {MAX_LENGTH}</span>
                                        <div className="flex gap-1.5">
                                            <button type="button" className={smallBtn} disabled={busy} onClick={() => setEditingId(null)}>
                                                취소
                                            </button>
                                            <button
                                                type="button"
                                                className={`${smallBtn} bg-[#1E4C9A] border-[#1E4C9A] text-white`}
                                                disabled={!canSave}
                                                onClick={() => saveEdit(r.reviewId)}
                                            >
                                                {busy ? "저장 중..." : "저장"}
                                            </button>
                                        </div>
                                    </div>
                                </div>
                            ) : (
                                <p className="review-content">{r.content}</p>
                            )}

                            {rowError?.id === r.reviewId && (
                                <p role="alert" className="mt-2 text-sm text-[#b42318]">{rowError.message}</p>
                            )}
                        </li>
                    );
                })}
            </ul>

            {loading ? (
                <p className="review-content">리뷰를 불러오는 중이에요...</p>
            ) : error ? (
                <p className="review-content">{getErrorMessage(error, REVIEW_ERRORS)}</p>
            ) : reviews.length === 0 ? (
                <p className="review-content">아직 작성된 리뷰가 없어요.</p>
            ) : (
                hasNext && (
                    <button
                        type="button"
                        className="w-full mt-3 h-10 text-sm rounded-lg border border-[#DCE6F0] bg-white cursor-pointer disabled:opacity-60"
                        disabled={loadingMore}
                        onClick={loadMore}
                    >
                        {loadingMore ? "불러오는 중..." : "리뷰 더보기"}
                    </button>
                )
            )}
        </section>
    );
}
