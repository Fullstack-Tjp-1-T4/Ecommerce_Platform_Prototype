import { useSyncExternalStore } from "react";
import { AUTH_CHANGED_EVENT, getAccessToken } from "../api/client";

// 로그인 상태인지: 저장된 토큰(JWT)이 있고 아직 만료 전이면 true
// 화면 표시에만 씀 (실제 권한 확인은 백엔드가 함)
function isLoggedIn(): boolean {
    const token = getAccessToken();
    if (!token) return false;
    try {
        const payload = token.split(".")[1].replace(/-/g, "+").replace(/_/g, "/");
        const { exp } = JSON.parse(atob(payload)) as { exp?: number };
        return exp === undefined || exp * 1000 > Date.now();
    } catch {
        return false;
    }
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
