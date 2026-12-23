import { Image as ImageIcon, Star } from "lucide-react";
import SafeImage from "./SafeImage";
import { REMOTE_AREA_UNAVAILABLE_TEXT } from "../api/products";

type ImageProps = {
    image?: string;      // 사진 경로 (비워두면 빈 자리 표시). "/uploads/..."는 API_BASE_URL을 붙여 보여줌, http·blob 주소는 그대로
    name?: string;       // 상품명
    category?: string;   // 카테고리 (캐릭터 굿즈 / 봉제인형 / 피규어)
    status?: string;     // 상태 (신상 / 중고 / 단종)
    recruit?: string;    // 모집 상태
    price?: number;      // 공동구매가
    shippingText?: string; // 배송비 비교  "개별 ₩38,000 → 공동 ₩9,500, 75% 절감" (없으면 숨김)
    joined?: number;     // 현재 모집 인원
    goal?: number;       // 목표 인원 (넘기지 않으면 모집현황을 표시하지 않음)
    deadline?: string;   // 모집 마감일 (예: "2026-12-13")
    hasGroupBuy?: boolean; // false면 공동구매 없는 상품 (판매가만 표시)
    showRemaining?: boolean; // false면 남은 수량 숨김 (모바일 카드)
    // 백엔드가 계산해 주는 값 (있으면 직접 계산하지 않고 이 값을 씀)
    rate?: number;       // 달성률 0~100
    remaining?: number;  // 남은 수량
    dDay?: number;       // 마감까지 남은 일수
    dDayText?: string;  // 마감 표시 문구 (있으면 dDay 대신 사용, 예: 마감 시각이 지났으면 "마감")
    country?: string;  // 원산지 (예: 일본, 없으면 숨김)
    remoteUnavailable?: boolean; // true면 "제주·도서산간 배송 불가" 안내
    rating?: number;      // 평균 평점 0~5 (백엔드 avgRating)
    reviewCount?: number; // 리뷰 수 (0이면 평점 줄을 숨김)
};


function formatDday(days: number) {
    if (days > 0) return `D-${days}`;
    if (days === 0) return "D-Day";
    return "마감";
}

function getDday(deadline: string) {
    const today = new Date();
    today.setHours(0, 0, 0, 0);
    const end = new Date(`${deadline}T00:00:00`);
    return formatDday(Math.round((end.getTime() - today.getTime()) / (1000 * 60 * 60 * 24)));
}

// "개별 ₩38,000 → 공동 ₩9,500, 75% 절감" → { from: "₩38,000", to: "₩9,500", rate: "75%" }
// 모양이 다르면 null (그때는 문장을 그대로 보여줌)
function parseShipping(text: string) {
    const m = text.match(/개별\s*(₩[\d,]+)\s*→\s*공동\s*(₩[\d,]+),\s*(\d+%)\s*절감/);
    return m ? { from: m[1], to: m[2], rate: m[3] } : null;
}

// 상품 카드 (메인·상품 목록 공통)
//   사진 → 카테고리·상태 한 줄 → 상품명 → 공동구매가 → 배송비 절감 → 모집 현황 → 평점
//   마감 임박(D-3 이내)이면 사진 위에 D-day를 붉게 표시
export default function Image({
    // 기본값은 비워 둠 (값이 빠졌을 때 가짜 상품 정보가 보이지 않게)
    image = "",
    name = "",
    category,
    status,
    recruit,
    price,
    shippingText,
    joined = 0,
    goal,
    deadline,
    hasGroupBuy = true,
    showRemaining = true,
    rate,
    remaining: remainingProp,
    dDay,
    dDayText,
    country,
    remoteUnavailable = false,
    rating = 0,
    reviewCount = 0,
}: ImageProps) {
    const remaining = remainingProp ?? (goal ? Math.max(goal - joined, 0) : 0);
    const percent = Math.min(rate ?? (goal ? (joined / goal) * 100 : 0), 100);
    const ddayLabel = dDayText ?? (dDay !== undefined ? formatDday(dDay) : deadline ? getDday(deadline) : "");
    const urgent = dDay !== undefined && dDay >= 0 && dDay <= 3 && ddayLabel !== "마감";
    const ship = shippingText ? parseShipping(shippingText) : null;
    const meta = [category, status, hasGroupBuy && country ? country : ""].filter(Boolean).join(" · ");
    const closed = hasGroupBuy && recruit && recruit !== "모집 중";

    return (
        <>
            <div className="pcard-media">
                {/* 사진이 없거나 불러오지 못하면 빈 이미지 자리 */}
                <SafeImage
                    src={image}
                    alt={name || "상품 사진"}
                    className="pcard-img"
                    fallback={
                        <div className="pcard-img pcard-img-empty" role="img" aria-label="이미지 준비 중">
                            <ImageIcon size={32} strokeWidth={1.25} />
                        </div>
                    }
                />
                {hasGroupBuy && ddayLabel && (
                    <span className={`pcard-flag ${urgent ? "urgent" : ""} ${ddayLabel === "마감" ? "closed" : ""}`}>
                        {ddayLabel}
                    </span>
                )}
            </div>

            <div className="pcard-body">
                {meta && <p className="pcard-meta">{meta}</p>}
                <p className="pcard-name">{name}</p>

                {/* 공동구매가 없는 상품(groupBuy=null)은 공동구매 정보를 통째로 숨김 */}
                {hasGroupBuy ? (
                    <>
                        {price != null && (
                            <p className="pcard-price">
                                <span className="pcard-price-value">₩{price.toLocaleString()}</span>
                                {closed && <span className="pcard-state">{recruit}</span>}
                            </p>
                        )}
                        {ship ? (
                            <p className="pcard-ship">
                                배송비 <s>{ship.from}</s> {ship.to}
                                <strong>{ship.rate} 절감</strong>
                            </p>
                        ) : (
                            shippingText && <p className="pcard-ship">{shippingText}</p>
                        )}
                        {remoteUnavailable && <p className="pcard-remote">{REMOTE_AREA_UNAVAILABLE_TEXT}</p>}
                    </>
                ) : (
                    <p className="pcard-none">진행 중인 공동구매 없음</p>
                )}

                {hasGroupBuy && goal !== undefined && (
                    <div className="pcard-progress">
                        <div className="pcard-bar" aria-hidden="true">
                            <div className="pcard-bar-fill" style={{ width: `${percent}%` }} />
                        </div>
                        <p className="pcard-progress-text">
                            <strong>{Math.round(percent)}%</strong>
                            <span>
                                {joined}/{goal}명{showRemaining && ` · 남은 ${remaining}개`}
                            </span>
                        </p>
                    </div>
                )}

                {/* 평균 평점: 카드 맨 아래에 항상 표시 (평점순 정렬 결과를 카드끼리 비교할 수 있게)
                    리뷰가 없으면 0.0 (별은 회색) */}
                <p
                    className={`pcard-rating ${reviewCount > 0 ? "" : "empty"}`}
                    aria-label={`평균 평점 ${(reviewCount > 0 ? rating : 0).toFixed(1)}점, 리뷰 ${reviewCount}개`}
                >
                    <Star size={13} strokeWidth={0} fill="currentColor" aria-hidden="true" />
                    <span className="pcard-rating-value">{(reviewCount > 0 ? rating : 0).toFixed(1)}</span>
                    <span className="pcard-rating-count">리뷰 {reviewCount.toLocaleString()}</span>
                </p>
            </div>
        </>
    );
}
