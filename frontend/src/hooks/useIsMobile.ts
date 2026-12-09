import { useSyncExternalStore } from "react";

// 768px 미만이면 모바일 화면 (Tailwind md 기준과 같음)
const QUERY = "(max-width: 767px)";

function subscribe(onChange: () => void) {
    const media = window.matchMedia(QUERY);
    media.addEventListener("change", onChange);
    return () => media.removeEventListener("change", onChange);
}

// 화면 폭이 바뀌면 자동으로 다시 그려짐 → PC/모바일 화면을 따로 그릴 때 사용
export default function useIsMobile() {
    return useSyncExternalStore(
        subscribe,
        () => window.matchMedia(QUERY).matches,
        () => false
    );
}
