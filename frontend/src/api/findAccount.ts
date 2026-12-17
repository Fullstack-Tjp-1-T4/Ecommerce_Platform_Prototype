import { ApiError, apiPost, ERROR_CODE, USE_MOCK } from "./client";

// 이메일로 찾기 (로그인 전에 씀)
// ※ 백엔드에 아직 없는 API. 아래 형식으로 만들어 달라고 요청할 것 (비회원 허용 URL 추가가 필요해 팀장 확인 필요)
//     POST /api/auth/find-account  { email }
//       200 data: { provider: "LOCAL" | "KAKAO" | "GOOGLE" }  가입 방법
//       404 MEMBER_002  등록되지 않은 이메일 (탈퇴 회원 포함)
//       429             요청이 너무 많음 (남의 이메일로 가입 여부를 계속 알아보지 못하게)
//     이메일이 주소·로그에 남지 않게 GET이 아니라 POST로 보냄

// 백엔드 AuthProvider 기준
export type SignupProvider = "LOCAL" | "KAKAO" | "GOOGLE";

export type FindAccountResult =
    | { status: "found"; provider: SignupProvider }
    | { status: "notFound" }
    | { status: "notReady" }; // 백엔드에 API가 아직 없음

export async function findAccount(email: string): Promise<FindAccountResult> {
    if (USE_MOCK) return mockFindAccount(email);
    try {
        const { provider } = await apiPost<{ provider: SignupProvider }>("/api/auth/find-account", { email });
        return { status: "found", provider };
    } catch (e) {
        if (!(e instanceof ApiError)) throw e;
        if (e.code === ERROR_CODE.MEMBER_NOT_FOUND) return { status: "notFound" };
        // API가 없으면 비회원은 401(로그인 필요), 로그인한 회원은 404·405가 옴
        if ([401, 404, 405].includes(e.status)) return { status: "notReady" };
        throw e;
    }
}

// ---------------- 예시 데이터 (USE_MOCK) ----------------
const mockAccounts: Record<string, SignupProvider> = {
    "user@example.com": "LOCAL",
    "kakao@example.com": "KAKAO",
    "google@example.com": "GOOGLE",
};

function mockFindAccount(email: string): FindAccountResult {
    const provider = mockAccounts[email.toLowerCase()];
    return provider ? { status: "found", provider } : { status: "notFound" };
}
