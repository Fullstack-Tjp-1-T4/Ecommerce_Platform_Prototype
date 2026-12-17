import { ApiError, apiPost, clearTokens, getAccessToken, saveTokens, USE_MOCK } from "./client";

type TokenResponse = { accessToken: string; refreshToken: string };

// 로그인 (POST /api/auth/login): 성공하면 두 토큰을 저장하고 상단 메뉴 로그인 표시를 바로 바꿈
// rememberMe(로그인 상태 유지): true면 Refresh 7일 + localStorage, false면 30분 + sessionStorage
// 실패는 ApiError (AUTH_001 이메일·비밀번호 불일치, AUTH_006 5번 실패 10분 잠금, COMMON_001 입력값 오류)
// 예시 데이터 모드(USE_MOCK)에서는 서버가 없으니 로그인할 수 없음
export async function login(email: string, password: string, rememberMe = false): Promise<void> {
    if (USE_MOCK) {
        throw new ApiError(503, "", "백엔드 주소(VITE_API_BASE_URL)가 없어 로그인할 수 없어요.");
    }
    clearTokens(); // 예전(만료된) 토큰이 로그인 요청에 같이 붙지 않게
    const tokens = await apiPost<TokenResponse>("/api/auth/login", { email, password, rememberMe });
    saveTokens(tokens.accessToken, tokens.refreshToken, rememberMe);
}

// 로그인 뒤 돌아갈 주소: 우리 사이트 안 주소(/로 시작, //·/\ 제외)만 허용. 아니면 null
export function safeRedirectPath(value: string | null | undefined): string | null {
    if (!value || !value.startsWith("/") || value.startsWith("//") || value.startsWith("/\\")) return null;
    if (value === "/login" || value.startsWith("/login?") || value.startsWith("/login-new")) return null;
    return value;
}

// 로그인이 필요한 화면에서 로그인 화면으로 보낼 때 넘기는 값
// 로그인 뒤 그 화면으로 같은 state(예: 주문 요약의 배송 정보)와 함께 돌아감 (새로고침 등으로 state가 없으면 ?redirect=)
export type LoginLocationState = { from?: { pathname: string; search?: string; state?: unknown } };

// 로그인 화면 주소: /login?redirect=지금주소
export function loginPath(redirect: string): string {
    const safe = safeRedirectPath(redirect);
    return safe ? `/login?redirect=${encodeURIComponent(safe)}` : "/login";
}

// 로그아웃 (POST /api/auth/logout): 백엔드에서 Refresh Token 삭제 + 지금 Access Token 사용 중지
// 서버 요청이 실패해도(토큰 만료 401 등) 이 기기에 저장된 토큰은 항상 지움
// 예시 데이터 모드(USE_MOCK)에서는 서버가 없으니 토큰만 지움
export async function logout() {
    try {
        if (!USE_MOCK && getAccessToken()) await apiPost<void>("/api/auth/logout", undefined);
    } catch {
        // 이미 만료됐거나 서버에 연결할 수 없어도 이 기기에서는 로그아웃 처리
    } finally {
        clearTokens();
    }
}
