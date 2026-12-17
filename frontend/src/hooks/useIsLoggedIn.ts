import { useSyncExternalStore } from "react";
import { AUTH_CHANGED_EVENT, hasValidSession } from "../api/client";

// 로그인 상태인지: Access Token이 살아 있거나, 만료됐어도 Refresh Token이 살아 있으면 true (다음 요청 때 자동 재발급)
// 화면 표시에만 씀 (실제 권한 확인은 백엔드가 함)
function isLoggedIn(): boolean {
    return hasValidSession();
}

// 이 탭에서 토큰이 지워지거나(AUTH_CHANGED_EVENT) 다른 탭에서 로그인·로그아웃하면(storage) 다시 확인
function subscribe(onChange: () => void) {
    window.addEventListener(AUTH_CHANGED_EVENT, onChange);
    window.addEventListener("storage", onChange);
    return () => {
        window.removeEventListener(AUTH_CHANGED_EVENT, onChange);
        window.removeEventListener("storage", onChange);
    };
}

export default function useIsLoggedIn() {
    return useSyncExternalStore(subscribe, isLoggedIn, () => false);
}
