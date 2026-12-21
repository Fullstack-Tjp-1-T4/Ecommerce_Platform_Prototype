import { useState } from "react";
import { ApiError, getErrorMessage } from "../../api/client";
import { createReview, REVIEW_ERRORS, uploadReviewImages, type ReviewImage } from "../../api/reviews";
import Review, { type ReviewData } from "../review";
import type { MyOrderReview, MyOrderView } from "./useMyOrders";

// 마이페이지 > 리뷰 작성 (참여 내역의 [리뷰 작성]에서 열림)
// 리뷰 등록 (POST /api/reviews) — 응답별 화면 처리
//   201        → onDone(작성한 리뷰) + "등록됐어요" 안내
//   409 REVIEW_002 → 이미 쓴 주문: onDone(내용 없음) + 안내
//   400 COMMON_001 → 작성 화면에 그대로 두고 입력값 오류 표시 (고쳐서 다시 등록 가능)
//   400 REVIEW_003 / 401 / 403 AUTH_004 / 404 PRODUCT_001 → 작성 화면에 안내 표시
// 사진이 있으면 등록 후 받은 reviewId로 POST /api/reviews/{reviewId}/images (multipart files)
//   200 → 리뷰에 사진 목록 저장
//   실패 → 리뷰는 이미 등록됐으므로 그대로 두고 "작성한 리뷰 > 수정에서 다시 올려 달라"고 안내
type Props = {
  order: MyOrderView;
  onCancel: () => void;
  onDone: (orderId: number, review: MyOrderReview | undefined, notice: { kind: "success" | "info"; text: string }) => void;
};

export default function ReviewWrite({ order, onCancel, onDone }: Props) {
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState("");

  const submit = async (review: ReviewData) => {
    if (submitting) return;
    setSubmitting(true);
    setError("");
    try {
      const reviewId = await createReview({ orderItemId: order.id, productId: order.productId, rating: review.rating, content: review.content }, "myPage");
      let images: ReviewImage[] = [];
      let photoFailed = "";
      if (review.photos.length > 0) {
        try {
          images = await uploadReviewImages(reviewId, review.photos, "myPage");
        } catch (e) {
          photoFailed = getErrorMessage(e, REVIEW_ERRORS);
        }
      }
      onDone(
        order.id,
        { reviewId, rating: review.rating, content: review.content, writtenAt: new Date().toISOString(), images },
        photoFailed
          ? { kind: "info", text: `리뷰는 등록됐지만 사진을 올리지 못했어요. (${photoFailed}) 작성한 리뷰에서 [수정]을 눌러 다시 올려 주세요.` }
          : { kind: "success", text: "리뷰가 등록됐어요." }
      );
    } catch (e) {
      if (e instanceof ApiError && e.status === 409) {
        onDone(order.id, undefined, { kind: "info", text: getErrorMessage(e, REVIEW_ERRORS) });
        return;
      }
      setError(getErrorMessage(e, REVIEW_ERRORS));
    } finally {
      setSubmitting(false);
    }
  };

  return <Review target={order} onCancel={onCancel} onSubmit={submit} submitting={submitting} errorMessage={error} />;
}
