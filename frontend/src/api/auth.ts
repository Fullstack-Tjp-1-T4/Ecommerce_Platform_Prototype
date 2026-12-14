import { apiPost, clearTokens, getAccessToken, USE_MOCK } from "./client";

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
