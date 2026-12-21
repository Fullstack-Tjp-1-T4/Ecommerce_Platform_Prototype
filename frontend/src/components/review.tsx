import { useEffect, useRef, useState } from "react";
import { Image as ImageIcon, X } from "lucide-react";
import { MobileHeader } from "./MobileLayout";
import useIsMobile from "../hooks/useIsMobile";
import SafeImage from "./SafeImage";
import { checkReviewImage, REVIEW_IMAGE_ACCEPT, REVIEW_IMAGE_MAX_COUNT } from "../api/reviews";

export type ReviewTarget = {
  name: string;
  date: string;
  image: string;          // 상품 사진 ("/uploads/..." 상대 주소도 그대로 넘기면 됨)
  shippingSolo: number;   // 개별 배송비
  shippingGroup: number;  // 공동구매 실제 배송비
  saving?: number;        // 서버 savingAmount (있으면 이 값을 씀 → 리뷰 목록의 절감 인증 금액과 같음)
};


export type ReviewData = {
  rating: number;
  content: string;
  photos: File[];
};

type ReviewProps = {
  target: ReviewTarget;
  onCancel: () => void;
  onSubmit: (review: ReviewData) => void;
  submitting?: boolean;   // 등록 요청 중이면 버튼 비활성화
  errorMessage?: string;  // 등록 실패 안내 (REVIEW_002 / REVIEW_003 등)
};

const MAX_LENGTH = 500;
const MAX_PHOTOS = REVIEW_IMAGE_MAX_COUNT; // 백엔드 제한: 리뷰당 5장, jpg·png·webp, 장당 5MB

export default function Review({ target, onCancel, onSubmit, submitting = false, errorMessage }: ReviewProps) {
  const isMobile = useIsMobile();
  const [rating, setRating] = useState(0);
  const [content, setContent] = useState("");
  const [photos, setPhotos] = useState<{ file: File; url: string }[]>([]);
  const [photoError, setPhotoError] = useState("");

  // 미리보기 URL은 화면을 떠날 때 정리 (등록 실패 시에도 미리보기가 유지되도록)
  const photosRef = useRef(photos);
  useEffect(() => {
    photosRef.current = photos;
  }, [photos]);
  useEffect(() => () => photosRef.current.forEach((p) => URL.revokeObjectURL(p.url)), []);

  const saving = target.saving ?? target.shippingSolo - target.shippingGroup;
  const canSubmit = rating > 0 && content.trim().length > 0 && !submitting;
  const submitLabel = submitting ? "등록 중..." : "리뷰 등록";
  const errorBox = errorMessage && (
    <p role="alert" className="text-sm text-[#b42318] bg-[#fef3f2] border border-[#fecdca] rounded-lg px-3 py-2">
      {errorMessage}
    </p>
  );


  const addPhotos = (files: FileList | null) => {
    if (!files) return;
    // 형식·크기가 맞지 않는 사진은 빼고 이유를 보여 줌 (서버에 보내기 전에 거름)
    const picked = Array.from(files);
    const valid = picked.filter((f) => !checkReviewImage(f));
    const room = MAX_PHOTOS - photos.length;
    const reasons = picked.map(checkReviewImage).filter((m): m is string => !!m);
    if (valid.length > room) reasons.push(`사진은 ${MAX_PHOTOS}장까지 올릴 수 있어요.`);
    setPhotoError([...new Set(reasons)].join(" "));
    const added = valid.slice(0, room).map((file) => ({ file, url: URL.createObjectURL(file) }));
    setPhotos((prev) => [...prev, ...added]);
  };


  const removePhoto = (index: number) => {
    URL.revokeObjectURL(photos[index].url);
    setPhotos((prev) => prev.filter((_, i) => i !== index));
    setPhotoError("");
  };

  const handleSubmit = () => {
    if (!canSubmit) return;
    onSubmit({ rating, content: content.trim(), photos: photos.map((p) => p.file) });
  };

  // ---------- PC·모바일 공통 부분 ----------
  const photoSize = isMobile ? "w-[72px] h-[72px]" : "w-[60px] h-[60px]";

  const calcBox = (
    <div className={`${isMobile ? "p-4 gap-2" : "mt-3 p-3 gap-1.5"} rounded-xl bg-[#f7f5ff] border border-[#DCE6F0] flex flex-col`}>
      <p className={`${isMobile ? "text-sm" : "text-xs"} font-bold mb-1`}>배송비 절감 인증 (자동 입력)</p>
      <div className={`flex justify-between ${isMobile ? "text-sm" : "text-xs"} text-[#6b6880]`}>
        <span>개별 배송비</span>
        <span>₩{target.shippingSolo.toLocaleString()}</span>
      </div>
      <div className={`flex justify-between ${isMobile ? "text-sm" : "text-xs"} text-[#6b6880]`}>
        <span>공동구매 실제 배송비</span>
        <span>₩{target.shippingGroup.toLocaleString()}</span>
      </div>
      <div className={`flex justify-between mt-1 pt-2 border-t border-[#DCE6F0] ${isMobile ? "text-base" : "text-sm"} font-bold text-[#15803d]`}>
        <span>절감액</span>
        <span>₩{saving.toLocaleString()}</span>
      </div>
    </div>
  );

  const ratingBox = (
    <div className="p-4 rounded-xl border border-[#DCE6F0]">
      <p className="text-sm font-bold">공동구매 만족도</p>
      {/* 별점은 마우스를 따라 바뀌지 않고, 누른 점수로만 고정됨 */}
      <div className="flex gap-1 mt-3">
        {[1, 2, 3, 4, 5].map((n) => (
          <button
            key={n}
            type="button"
            aria-label={`${n}점`}
            className={`text-4xl leading-none cursor-pointer ${
              n <= rating ? "text-[#d97706]" : "text-[#BBD8EB]"
            }`}
            onClick={() => setRating(n)}
          >
            ★
          </button>
        ))}
      </div>
      <p className="mt-2 text-xs text-[#6b6880]">별을 눌러 평가해 주세요 ({rating} / 5)</p>
    </div>
  );

  const photoBox = (
    <div>
      <p className="text-sm font-bold">
        사진 첨부 (선택) <span className="font-normal text-xs text-[#6b6880]">{photos.length} / {MAX_PHOTOS} · jpg·png·webp, 장당 5MB</span>
      </p>
      <div className="flex flex-wrap gap-2 mt-2">
        {photos.length < MAX_PHOTOS && (
          <label
            className={`${photoSize} rounded-lg border ${
              isMobile ? "border-dashed border-[#9DBEDC]" : "border-[#DCE6F0]"
            } flex items-center justify-center text-xl text-[#6b6880] cursor-pointer hover:border-[#1E4C9A]`}
          >
            +
            <input
              type="file"
              accept={REVIEW_IMAGE_ACCEPT}
              multiple
              className="hidden"
              onChange={(e) => {
                addPhotos(e.target.files);
                e.target.value = "";
              }}
            />
          </label>
        )}
        {photos.map((p, i) => (
          <div key={p.url} className={`relative ${photoSize}`}>
            <img src={p.url} alt="" className="w-full h-full object-cover rounded-lg" />
            <button
              type="button"
              aria-label="사진 삭제"
              className="absolute -top-1.5 -right-1.5 w-5 h-5 rounded-full bg-[#1f1b2e] text-white flex items-center justify-center cursor-pointer"
              onClick={() => removePhoto(i)}
            >
              <X size={12} />
            </button>
          </div>
        ))}
      </div>
      {photoError && (
        <p role="alert" className="mt-1.5 text-xs text-[#b42318]">
          {photoError}
        </p>
      )}
    </div>
  );

  const contentBox = (
    <div className="flex flex-col">
      <p className="text-sm font-bold">리뷰 내용</p>
      <textarea
        className={`mt-2 ${isMobile ? "h-[120px]" : "h-[110px]"} p-3 text-sm rounded-lg bg-[#f7f5ff] border border-[#DCE6F0] outline-none resize-none focus:border-[#1E4C9A]`}
        value={content}
        maxLength={MAX_LENGTH}
        onChange={(e) => setContent(e.target.value)}
        placeholder="배송 경험을 남겨 주세요"
      />
      <p className="mt-1 text-right text-[11px] text-[#6b6880]">
        {content.length} / {MAX_LENGTH}
      </p>
    </div>
  );

  const submitClass =
    "h-12 text-sm font-bold text-white rounded-lg bg-[#1E4C9A] cursor-pointer disabled:bg-[#9DBEDC] disabled:cursor-not-allowed";

  // ---------- 모바일 (M6) ----------
  if (isMobile) {
    return (
      <div className="min-h-screen pb-24 bg-white text-[#1f1b2e]">
        <MobileHeader title="리뷰 작성" onBack={onCancel} icons={false} />

        <div className="flex flex-col gap-5 px-4 pt-4">
          {/* 상품 정보 */}
          <div className="flex items-center gap-3">
            <SafeImage
              src={target.image}
              alt={target.name}
              className="w-14 h-14 rounded-lg object-cover"
              fallback={
                <div className="w-14 h-14 rounded-lg bg-[#fde4f0] flex items-center justify-center text-[#6F9ACB]">
                  <ImageIcon size={22} />
                </div>
              }
            />
            <div>
              <p className="font-bold">{target.name}</p>
              <p className="text-xs text-[#6b6880]">구매 확정 · {target.date}</p>
            </div>
          </div>

          {calcBox}
          {ratingBox}
          {photoBox}
          {contentBox}
          {errorBox}
        </div>

        {/* 하단 고정 등록 버튼 */}
        <div className="fixed bottom-0 inset-x-0 z-40 px-4 py-3 bg-white border-t border-[#DCE6F0]">
          <button type="button" className={`w-full ${submitClass}`} disabled={!canSubmit} onClick={handleSubmit}>
            {submitLabel}
          </button>
        </div>
      </div>
    );
  }

  // ---------- PC ----------
  return (
    <section className="site-container pt-6 pb-16 text-[#1f1b2e]">
      <h1 className="text-xl font-bold">리뷰 작성</h1>

      <div className="flex gap-6 mt-6 items-start">
        <div className="flex-1 min-w-0">
          <SafeImage
            src={target.image}
            alt={target.name}
            className="w-full aspect-[4/3] object-cover rounded-xl"
            fallback={
              <div className="w-full aspect-[4/3] rounded-xl bg-[#dcfce7] flex items-center justify-center text-[#6F9ACB]">
                <ImageIcon size={22} />
              </div>
            }
          />

          <p className="mt-3 font-bold">{target.name}</p>
          <p className="text-xs text-[#6b6880]">구매 확정 · {target.date}</p>

          {calcBox}
        </div>

        <div className="flex-1 min-w-0 flex flex-col gap-4">
          {ratingBox}
          {photoBox}
          {contentBox}
          {errorBox}

          <div className="flex gap-2">
            <button
              type="button"
              className="flex-1 h-11 text-sm rounded-lg border border-[#DCE6F0] bg-white cursor-pointer"
              onClick={onCancel}
            >
              취소
            </button>
            <button
              type="button"
              className={`flex-[2] ${submitClass.replace("h-12", "h-11")}`}
              disabled={!canSubmit}
              onClick={handleSubmit}
            >
              {submitLabel}
            </button>
          </div>
        </div>
      </div>
    </section>
  );
}
