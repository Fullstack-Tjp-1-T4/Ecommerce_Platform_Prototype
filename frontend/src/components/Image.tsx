type ImageProps = {
    image?: string;      // 사진 경로 (비워두면 빈 자리 표시)
    name?: string;       // 상품명
    category?: string;   // 카테고리 (캐릭터 굿즈 / 봉제인형 / 피규어)
    status?: string;     // 상태 (신상 / 중고 / 단종)
    recruit?: string;    // 모집 상태
    price?: number;      // 공동구매가
    saving?: number;     // 배송비 절감액
    joined?: number;     // 현재 모집 인원
    goal?: number;       // 목표 인원 (넘기지 않으면 모집현황을 표시하지 않음)
    deadline?: string;   // 모집 마감일 (예: "2026-12-13")
    hasGroupBuy?: boolean; // false면 공동구매 없는 상품 (판매가만 표시)
};

// 마감일까지 남은 날짜를 "D-5" / "D-Day" / "마감" 으로 변환
function getDday(deadline: string) {
    const today = new Date();
    today.setHours(0, 0, 0, 0);
    const end = new Date(`${deadline}T00:00:00`);
    const diff = Math.round((end.getTime() - today.getTime()) / (1000 * 60 * 60 * 24));
    if (diff > 0) return `D-${diff}`;
    if (diff === 0) return "D-Day";
    return "마감";
}

export default function Image({
    image = "/doll1.jpg",
    name = "단종 굿즈 세트",
    category,
    status = "신상",
    recruit = "모집 중",
    price = 89000,
    saving = 28000,
    joined = 0,
    goal,
    deadline,
    hasGroupBuy = true,
}: ImageProps) {
    const imgClass = "aspect-square w-[300px] object-cover rounded-lg mt-8 ml-1";
    const remaining = goal ? Math.max(goal - joined, 0) : 0;            
    const percent = goal ? Math.min((joined / goal) * 100, 100) : 0;   

    return (
        <>
            {image ? (
                <img src={image} alt={name} className={imgClass} />
            ) : (
                <div className={`${imgClass} bg-gray-100 flex items-center justify-center text-gray-400 text-sm`}>
                    이미지 준비 중
                </div>
            )}
            <div className="flex flex-row gap-3 mt-2 ml-1">
                {category && <p className="category-badge">{category}</p>}
                <p className="newproduct">{status}</p>
                {hasGroupBuy && <p className="stating">{recruit}</p>}
            </div>
            <div className="flex flex-col text-md gap-0.5 justify-center ml-1 mt-2">
                <p>{name}</p>
                {hasGroupBuy ? (
                    <>
                        <p className="font-bold">공동구매가 ￦{price.toLocaleString()}</p>
                        {saving > 0 && (
                            <p className="text-green-600 text-sm">배송비 약 ￦{saving.toLocaleString()} 절감</p>
                        )}
                    </>
                ) : (
                    <>
                        <p className="font-bold">판매가 ￦{price.toLocaleString()}</p>
                        <p className="text-gray-400 text-sm">진행 중인 공동구매가 없어요</p>
                    </>
                )}
            </div>
            {hasGroupBuy && goal !== undefined && (
                <div className="ml-1 mt-2">
                    <div className="h-1.5 w-full rounded-full bg-[#ebe8ff] overflow-hidden">
                        <div
                            className="h-full rounded-full bg-[#6c47ff]"
                            style={{ width: `${percent}%` }}
                        />
                    </div>
                    <p className="mt-1.5 text-xs text-gray-500">
                        {joined}/{goal}명 모집 · 남은 수량 {remaining}개
                        {deadline && ` · ${getDday(deadline)}`}
                    </p>
                </div>
            )}
        </>
    );
}
