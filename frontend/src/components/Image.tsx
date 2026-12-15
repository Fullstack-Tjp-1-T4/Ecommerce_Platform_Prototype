import { Image as ImageIcon } from "lucide-react";
import SafeImage from "./SafeImage";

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
    rating = 0,
    reviewCount = 0,
}: ImageProps) {
    // 카드 폭에 맞춰 정사각형 (목록에서는 부모 그리드 폭을 따름)
    const imgClass = "aspect-square w-[300px] object-cover rounded-xl mt-8";
    const remaining = remainingProp ?? (goal ? Math.max(goal - joined, 0) : 0);
    const percent = Math.min(rate ?? (goal ? (joined / goal) * 100 : 0), 100);
    const ddayLabel = dDayText ?? (dDay !== undefined ? formatDday(dDay) : deadline ? getDday(deadline) : "");

    return (
        <>
            {/* 사진이 없거나 불러오지 못하면 빈 이미지 자리 */}
            <SafeImage
                src={image}
                alt={name || "상품 사진"}
                className={imgClass}
                fallback={
                    <div
                        className={`${imgClass} bg-sky-light flex items-center justify-center text-sky-deep`}
                        role="img"
                        aria-label="이미지 준비 중"
                    >
                        <ImageIcon size={36} strokeWidth={1.5} />
                    </div>
                }
            />
            <div className="flex flex-row flex-wrap gap-1.5 mt-3">
                {category && <p className="category-badge">{category}</p>}
                {status && <p className="newproduct">{status}</p>}
                {hasGroupBuy && recruit && <p className="stating">{recruit}</p>}
            </div>
            <div className="flex flex-col gap-1 justify-center mt-2">
                <p className="font-medium text-ink">{name}</p>
                {/* 공동구매가 없는 상품(groupBuy=null)은 공동구매 정보를 통째로 숨김 */}
                {hasGroupBuy && (
                    <>
                        {price != null && <p className="text-lg font-bold text-ink">₩{price.toLocaleString()}</p>}
                        {shippingText && (
                            <p className="self-start px-2 py-1 rounded-md bg-sky text-primary text-xs">{shippingText}</p>
                        )}
                        {country && <p className="text-gray-500 text-sm">원산지 {country}</p>}
                    </>
                )}
            </div>
            {hasGroupBuy && goal !== undefined && (
                <div className="mt-2">
                    <div className="h-1.5 w-full rounded-full bg-sky overflow-hidden">
                        <div
                            className="h-full rounded-full bg-sky-deep"
                            style={{ width: `${percent}%` }}
                        />
                    </div>
                    <p className="mt-1.5 text-xs text-gray-500">
                        {Math.round(percent)}% · {joined}/{goal}명 모집{showRemaining && ` · 남은 수량 ${remaining}개`}
                        {ddayLabel && ` · ${ddayLabel}`}
                    </p>
                </div>
            )}
            {/* 평균 평점: 카드 맨 아래에 항상 표시 (평점순 정렬 결과를 카드끼리 비교할 수 있게)
                리뷰가 없으면 0.0 (별은 회색) */}
            <p
                className="mt-2 flex items-center gap-1 text-sm text-ink"
                aria-label={`평균 평점 ${(reviewCount > 0 ? rating : 0).toFixed(1)}점, 리뷰 ${reviewCount}개`}
            >
                <span className={reviewCount > 0 ? "text-[#f5b301]" : "text-gray-300"}>★</span>
                <span className="font-semibold">{(reviewCount > 0 ? rating : 0).toFixed(1)}</span>
                <span className="text-xs text-gray-500">(리뷰 {reviewCount.toLocaleString()})</span>
            </p>
        </>
    );
}
