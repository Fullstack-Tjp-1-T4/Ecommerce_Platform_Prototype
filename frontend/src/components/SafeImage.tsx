import { useState, type ReactNode } from "react";
import { resolveImageUrl } from "../api/client";

// 백엔드·외부 이미지 공통 <img>
// - src: 백엔드 값 그대로 ("/uploads/..." 상대 주소 또는 "https://..." 외부 주소). resolveImageUrl로 감쌈
// - 주소가 비었거나 불러오기에 실패하면 fallback(빈 이미지 자리)을 보여줌
//   ※ 이미지 실패는 오류 코드를 받을 수 없음: <img>는 응답 본문을 읽지 못하고 onError만 옴
//     (업로드 파일이 없으면 백엔드는 404 COMMON_003, 외부 주소는 백엔드를 거치지 않음)
// - referrerPolicy="no-referrer": 다른 사이트에서 쓰는 걸 막는(핫링크 차단) 외부 이미지도 보이게
type SafeImageProps = {
    src: string | null | undefined;
    alt?: string;
    className?: string;
    fallback: ReactNode;
};

export default function SafeImage({ src, alt = "", className, fallback }: SafeImageProps) {
    const url = resolveImageUrl(src);
    // 실패한 주소를 기억 → 주소가 바뀌면 다시 시도
    const [failedUrl, setFailedUrl] = useState<string | null>(null);
    if (!url || failedUrl === url) return <>{fallback}</>;
    return (
        <img
            src={url}
            alt={alt}
            className={className}
            referrerPolicy="no-referrer"
            onError={() => setFailedUrl(url)}
        />
    );
}
