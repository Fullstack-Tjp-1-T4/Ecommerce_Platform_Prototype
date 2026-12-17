import { apiPost, clearTokens, saveTokens, USE_MOCK } from "./client";
import { safeRedirectPath } from "./auth";

// 카카오·구글로 시작하기 (OAuth 인가 코드 방식)
//   1) startSocialLogin: 카카오/구글 로그인 화면으로 이동
//   2) 로그인하면 /oauth/{provider}/callback?code=...&state=... 로 돌아옴 (SocialCallback 화면)
//   3) completeSocialLogin: code를 백엔드에 보내고 우리 서비스 토큰을 받아 저장
//
//     POST /api/auth/social/{provider}  { code, redirectUri }  → 로그인과 같은 TokenResponse
//     처음 온 회원이면 백엔드가 가입 처리까지 하고 토큰을 줌 (백엔드 SocialAuthService)
// ※ Client Secret은 절대 프론트에 넣지 않음 (VITE_ 값은 누구나 볼 수 있음) → 백엔드 .env에만

export type SocialProvider = "kakao" | "google";

export const providerLabel: Record<SocialProvider, string> = { kakao: "카카오", google: "구글" };

export function isSocialProvider(value: string | undefined): value is SocialProvider {
    return value === "kakao" || value === "google";
}

// .env.local 값 (공개돼도 되는 앱 식별 값)
const clientIds: Record<SocialProvider, string> = {
    kakao: ((import.meta.env.VITE_KAKAO_REST_API_KEY as string | undefined) ?? "").trim(),
    google: ((import.meta.env.VITE_GOOGLE_CLIENT_ID as string | undefined) ?? "").trim(),
};

const authorizeUrls: Record<SocialProvider, string> = {
    kakao: "https://kauth.kakao.com/oauth/authorize",
    google: "https://accounts.google.com/o/oauth2/v2/auth",
};

// 화면에 그대로 보여줄 문구가 담긴 오류
export class SocialLoginError extends Error {}

// 카카오·구글 콘솔에 등록한 주소와 글자 하나까지 같아야 함
export function redirectUri(provider: SocialProvider) {
    return `${window.location.origin}/oauth/${provider}/callback`;
}

// state: 내가 시작한 로그인이 맞는지 돌아왔을 때 확인하는 임의 값 (CSRF 방지)
const stateKey = (provider: SocialProvider) => `oauthState:${provider}`;
// 로그인 뒤 돌아갈 우리 사이트 주소 (구글을 다녀오면 화면 state가 사라지므로 sessionStorage에 보관)
const redirectKey = (provider: SocialProvider) => `oauthRedirect:${provider}`;
// 로그인 상태 유지 체크 여부 (리다이렉트를 다녀와도 콜백에서 쓸 수 있게 sessionStorage에 잠깐 보관, 콜백에서 지움)
const rememberKey = (provider: SocialProvider) => `oauthRemember:${provider}`;

// 콜백 화면에서 한 번만 꺼내 씀. 사이트 안 주소가 아니면 null
export function takeSocialRedirect(provider: SocialProvider): string | null {
    const saved = sessionStorage.getItem(redirectKey(provider));
    sessionStorage.removeItem(redirectKey(provider));
    return safeRedirectPath(saved);
}

export function startSocialLogin(provider: SocialProvider, redirect?: string | null, rememberMe = false) {
    const clientId = clientIds[provider];
    if (!clientId) {
        throw new SocialLoginError(`${providerLabel[provider]} 로그인은 아직 준비 중이에요.`);
    }
    const state = Array.from(crypto.getRandomValues(new Uint8Array(16)), (b) => b.toString(16).padStart(2, "0")).join("");
    sessionStorage.setItem(stateKey(provider), state);
    const safeRedirect = safeRedirectPath(redirect);
    if (safeRedirect) sessionStorage.setItem(redirectKey(provider), safeRedirect);
    else sessionStorage.removeItem(redirectKey(provider));
    if (rememberMe) sessionStorage.setItem(rememberKey(provider), "true");
    else sessionStorage.removeItem(rememberKey(provider));

    const params = new URLSearchParams({
        client_id: clientId,
        redirect_uri: redirectUri(provider),
        response_type: "code",
        state,
    });
    if (provider === "google") params.set("scope", "openid email profile");
    window.location.assign(`${authorizeUrls[provider]}?${params}`);
}

type TokenResponse = { accessToken: string; refreshToken: string };

async function exchange(provider: SocialProvider, query: URLSearchParams): Promise<void> {
    const savedState = sessionStorage.getItem(stateKey(provider));
    sessionStorage.removeItem(stateKey(provider));
    const rememberMe = sessionStorage.getItem(rememberKey(provider)) === "true";
    sessionStorage.removeItem(rememberKey(provider));
    if (!savedState || savedState !== query.get("state")) {
        throw new SocialLoginError("로그인 요청을 확인할 수 없어요. 처음부터 다시 시도해 주세요.");
    }
    if (query.get("error") === "access_denied") {
        throw new SocialLoginError(`${providerLabel[provider]} 로그인을 취소했어요.`);
    }
    const code = query.get("code");
    if (!code) {
        throw new SocialLoginError(`${providerLabel[provider]} 로그인에 실패했어요. 다시 시도해 주세요.`);
    }
    if (USE_MOCK) {
        throw new SocialLoginError(`${providerLabel[provider]} 인증은 됐지만, 백엔드가 연결되지 않아 가입을 마칠 수 없어요.`);
    }
    clearTokens(); // 예전(만료된) 토큰이 요청에 같이 붙지 않게
    const tokens = await apiPost<TokenResponse>(`/api/auth/social/${provider}`, { code, redirectUri: redirectUri(provider), rememberMe });
    saveTokens(tokens.accessToken, tokens.refreshToken, rememberMe); // 저장 + 상단 메뉴 로그인 표시 바로 바꿈
}

// code·state는 한 번만 쓸 수 있음 → 같은 주소로 두 번 불려도(StrictMode) 요청은 한 번만
const running = new Map<string, Promise<void>>();
export function completeSocialLogin(provider: SocialProvider, search: string): Promise<void> {
    const key = provider + search;
    let result = running.get(key);
    if (!result) {
        result = exchange(provider, new URLSearchParams(search));
        running.set(key, result);
    }
    return result;
}
