import { DISCOGS_ATTRIBUTION } from "../api/external";

// Discogs 출처 표시: Discogs 데이터(상품명·형식·국가·연도·레이블 등)를 보여 주는 곳 바로 옆에 둠
//   문구는 "Data provided by Discogs." 그대로, 링크는 그 데이터가 있는 discogs.com 페이지(sourceUrl / externalUrl)
//   검색 순위 전달을 막는 rel="nofollow"는 쓰지 않음 (새 탭용 noopener만) — docs/external-product-guide.md 5장
export default function DiscogsAttribution({ url, className = "" }: { url: string; className?: string }) {
    return (
        <a
            href={url}
            target="_blank"
            rel="noopener"
            className={`text-xs text-muted underline underline-offset-2 hover:text-primary ${className}`}
        >
            {DISCOGS_ATTRIBUTION}
        </a>
    );
}
