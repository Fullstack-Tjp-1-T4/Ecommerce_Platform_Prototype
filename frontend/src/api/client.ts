// 백엔드 호출 공통 코드
// .env.local 에 VITE_API_BASE_URL=http://localhost:8080 처럼 넣으면 그 백엔드를 호출함
// 비워두면:
//   - 개발 서버(npm run dev): 각 api 파일의 예시 데이터(mock)로 동작
//   - 배포 빌드(npm run build): 같은 도메인의 /api, /uploads 를 호출 (EC2 Caddy가 백엔드로 넘겨 줌)
export const API_BASE_URL = ((import.meta.env.VITE_API_BASE_URL as string | undefined) ?? "").trim().replace(/\/+$/, "");
export const USE_MOCK = !API_BASE_URL && import.meta.env.DEV;

// 이미지 주소: 백엔드가 "/uploads/..."(상대 주소) 또는 "https://..."(시연 데이터)로 줌
// http로 시작하면 그대로, 아니면 API_BASE_URL을 앞에 붙임 (blob:/data: 미리보기 주소도 그대로)
export function resolveImageUrl(url: string | null | undefined): string {
    if (!url) return "";
    if (/^(https?:|blob:|data:)/i.test(url)) return url;
    return `${API_BASE_URL}${url.startsWith("/") ? "" : "/"}${url}`;
}

// 백엔드 에러 응답: { code: "CATEGORY_001", message: "..." }
export class ApiError extends Error {
    status: number;
    code: string;
    data?: unknown; // 실패 응답의 data (예: 409 EXTERNAL_005 → { productId: 기존 상품 ID }), 없으면 undefined
    constructor(status: number, code: string, message: string, data?: unknown) {
        super(message);
        this.name = "ApiError";
        this.status = status;
        this.code = code;
        this.data = data;
    }
}

// 백엔드 에러 코드
export const ERROR_CODE = {
    CATEGORY_NOT_FOUND: "CATEGORY_001",
    GROUP_BUY_001: "GROUP_BUY_001",
    GROUP_BUY_NOT_FOUND: "GROUP_BUY_001",          // 404 공동구매 없음
    GROUP_BUY_002: "GROUP_BUY_002",                 // 400 기간 오류 (종료가 시작보다 뒤이고 지금보다 뒤여야 함)
    GROUP_BUY_TARGET_OVER_LIMIT: "GROUP_BUY_003",  // 목표 인원 > 한정 수량
    GROUP_BUY_NOT_JOINABLE: "GROUP_BUY_004",       // 400 참여할 수 없는 공동구매 (모집 중 아님·기간 밖·마감)
    GROUP_BUY_ALREADY_OPEN: "GROUP_BUY_005",       // 409 이미 모집 중인 공동구매가 있음
    GROUP_BUY_INVALID_MAX_PER_MEMBER: "GROUP_BUY_006", // 400 1인당 최대 수량이 1 미만이거나 한정 수량 ÷ 목표 인원(내림)보다 큼
    GROUP_BUY_PER_MEMBER_LIMIT_EXCEEDED: "GROUP_BUY_007", // 409 1인당 구매 가능 수량 초과 (이미 결제한 수량 포함)
    GROUP_BUY_INVALID_SHIPPING_FEE_TIERS: "GROUP_BUY_008", // 400 구간 배송비 순서 오류 (10명 미만 ≥ 10~19명 ≥ 20명 이상)
    SHIPPING_FEE_CHANGED: "ORDER_009",            // 409 결제 승인 때 인원 구간 배송비가 주문 때보다 올라감
    REVIEW_DUPLICATED: "REVIEW_002",               // 409 같은 주문 상품으로 이미 리뷰를 씀
    REVIEW_NOT_ALLOWED: "REVIEW_003",              // 400 구매 확정한 본인 주문 상품이 아님
    INVALID_INPUT: "COMMON_001",                   // 400 입력값 오류 (message에 이유가 옴)
    LOGIN_FAILED: "AUTH_001",                      // 401 이메일·비밀번호 불일치 (없는 계정·탈퇴 회원도 같은 코드)
    TOKEN_EXPIRED: "AUTH_002",                     // 401 토큰 만료
    TOKEN_INVALID: "AUTH_003",                     // 401 유효하지 않은 토큰
    ACCESS_DENIED: "AUTH_004",                     // 403 권한 없음 (리뷰는 일반 회원만, 상품 등록은 관리자만)
    LOGIN_REQUIRED: "AUTH_005",                    // 401 토큰 없음
    TOO_MANY_LOGIN_ATTEMPTS: "AUTH_006",           // 429 같은 이메일로 5번 연속 실패 → 10분 동안 로그인 차단
    SOCIAL_NOT_CONFIGURED: "AUTH_007",             // 503 서버에 소셜 로그인 설정 없음 (카카오는 아직 준비 중)
    SOCIAL_EMAIL_ALREADY_REGISTERED: "AUTH_008",   // 409 같은 이메일로 가입된 계정이 있음 (자동 연결 안 함)
    SOCIAL_EMAIL_NOT_VERIFIED: "AUTH_009",         // 400 이메일 인증이 안 된 소셜 계정
    SOCIAL_INVALID_REDIRECT_URI: "AUTH_010",       // 400 허용되지 않은 콜백 주소
    SOCIAL_PROVIDER_ERROR: "AUTH_011",             // 502 구글 서버 오류·응답 시간 초과
    SOCIAL_INVALID_CODE: "AUTH_012",               // 400 인가 코드 만료·재사용
    SOCIAL_PASSWORD_NOT_SUPPORTED: "MEMBER_006",   // 400 소셜 로그인 회원은 비밀번호 변경 불가
    PRODUCT_NOT_FOUND: "PRODUCT_001",              // 404 상품 없음
    UNSUPPORTED_IMAGE_TYPE: "PRODUCT_002",         // 400 지원하지 않는 이미지 형식 (jpg·jpeg·png·webp만)
    IMAGE_SIZE_EXCEEDED: "PRODUCT_003",            // 400 이미지 크기 초과 (장당 5MB)
    PRODUCT_IMAGE_NOT_FOUND: "PRODUCT_004",        // 404 상품 이미지 없음 (없는 imageId이거나 다른 상품의 이미지)
    PRODUCT_IMAGE_ORDER_DUPLICATED: "PRODUCT_005", // 400 사진 순서에 같은 imageId가 두 번 들어 있음
    PRODUCT_IMAGE_ORDER_MISMATCH: "PRODUCT_006",   // 409 사진 순서에 빠진 사진이 있음 (그 사이 다른 관리자가 사진을 추가함)
    REVIEW_NOT_FOUND: "REVIEW_001",                // 404 리뷰 없음 (이미 삭제됨)
    NOT_REVIEW_WRITER: "REVIEW_004",               // 403 본인 리뷰만 수정·삭제 가능
    REVIEW_IMAGE_NOT_FOUND: "REVIEW_005",          // 404 리뷰 사진 없음 (없는 imageId이거나 다른 리뷰의 사진)
    MEMBER_NOT_FOUND: "MEMBER_002",                // 404 회원 없음 (탈퇴 회원 포함)
    NICKNAME_DUPLICATED: "MEMBER_003",             // 409 이미 사용 중인 닉네임
    PASSWORD_MISMATCH: "MEMBER_004",               // 400 현재 비밀번호 불일치
    ADMIN_CANNOT_WITHDRAW: "MEMBER_005",           // 400 관리자 계정은 탈퇴 불가
    EXTERNAL_NOT_FOUND: "EXTERNAL_001",            // 404 외부 상품 없음·미리보기(가져오기) 대상 아님 (실물 형식·이미지가 있는 상품만)
    EXTERNAL_TOO_MANY_REQUESTS: "EXTERNAL_002",    // 429 외부 API 요청 한도 초과 (분당 60회, 서버 전체 공유)
    EXTERNAL_UPSTREAM_ERROR: "EXTERNAL_003",       // 502 외부 API 오류·응답 시간 초과
    EXTERNAL_NOT_CONFIGURED: "EXTERNAL_004",       // 503 외부 API 설정 오류 (토큰 없음·잘못된 토큰·지원하지 않는 소스)
    EXTERNAL_ALREADY_IMPORTED: "EXTERNAL_005",     // 409 이미 가져온 외부 상품 (data.productId = 기존 상품 ID)
} as const;

// 화면에 보여줄 안내 문구 (없는 코드는 백엔드 message를 그대로 사용)
const ERROR_MESSAGES: Record<string, string> = {
    [ERROR_CODE.CATEGORY_NOT_FOUND]: "카테고리가 없는 상품입니다.",
    [ERROR_CODE.GROUP_BUY_NOT_FOUND]: "공동구매를 찾을 수 없어요.",
    [ERROR_CODE.GROUP_BUY_002]: "모집 기간을 다시 확인해 주세요. 종료 일시는 시작 일시와 지금보다 뒤여야 해요.",
    [ERROR_CODE.GROUP_BUY_TARGET_OVER_LIMIT]:"목표 인원이 한정 수량보다 많아요.",
    [ERROR_CODE.GROUP_BUY_NOT_JOINABLE]: "지금은 참여할 수 없는 공동구매예요. 모집이 끝났거나 아직 시작 전이에요.",
    [ERROR_CODE.GROUP_BUY_ALREADY_OPEN]: "이 상품은 이미 모집 중인 공동구매가 있어요.",
    [ERROR_CODE.GROUP_BUY_INVALID_MAX_PER_MEMBER]: "1인당 최대 수량은 1개 이상, 한정 수량 ÷ 목표 인원(내림) 이하로 정해 주세요.",
    [ERROR_CODE.GROUP_BUY_INVALID_SHIPPING_FEE_TIERS]: "구간 배송비는 인원이 많은 구간일수록 같거나 낮게 정해 주세요. (10명 미만 ≥ 10~19명 ≥ 20명 이상)",
    [ERROR_CODE.SHIPPING_FEE_CHANGED]: "참여 인원이 바뀌어 배송비가 달라졌어요. 주문을 다시 해 주세요.",
    [ERROR_CODE.GROUP_BUY_PER_MEMBER_LIMIT_EXCEEDED]: "1인당 구매할 수 있는 수량을 넘었어요. 이미 결제한 수량을 포함해 수량을 줄여 주세요.",
    [ERROR_CODE.REVIEW_DUPLICATED]: "이미 리뷰를 작성한 주문 상품이에요.",
    [ERROR_CODE.REVIEW_NOT_ALLOWED]: "구매 확정한 본인 주문 상품만 리뷰를 쓸 수 있어요. (취소됐거나 아직 구매 확정 전인 주문은 쓸 수 없어요)",
    [ERROR_CODE.TOKEN_EXPIRED]: "로그인이 만료됐어요. 다시 로그인해 주세요.",
    [ERROR_CODE.TOKEN_INVALID]: "로그인 정보가 올바르지 않아요. 다시 로그인해 주세요.",
    [ERROR_CODE.LOGIN_REQUIRED]: "로그인이 필요해요.",
    [ERROR_CODE.LOGIN_FAILED]: "이메일 또는 비밀번호가 맞지 않아요.",
    [ERROR_CODE.SOCIAL_NOT_CONFIGURED]: "지금은 이 방법으로 로그인할 수 없어요. 이메일로 로그인해 주세요.",
    [ERROR_CODE.SOCIAL_EMAIL_ALREADY_REGISTERED]: "이미 이메일로 가입된 계정이에요. 이메일과 비밀번호로 로그인해 주세요.",
    [ERROR_CODE.SOCIAL_EMAIL_NOT_VERIFIED]: "이메일 인증이 끝난 구글 계정만 쓸 수 있어요. 다른 계정으로 시도해 주세요.",
    [ERROR_CODE.SOCIAL_INVALID_REDIRECT_URI]: "허용되지 않은 주소에서 시작한 로그인이에요. 로그인 화면에서 다시 시도해 주세요.",
    [ERROR_CODE.SOCIAL_PROVIDER_ERROR]: "구글과 연결하지 못했어요. 잠시 후 다시 시도해 주세요.",
    [ERROR_CODE.SOCIAL_INVALID_CODE]: "로그인 시간이 지났어요. 처음부터 다시 시도해 주세요.",
    [ERROR_CODE.SOCIAL_PASSWORD_NOT_SUPPORTED]: "구글로 가입한 계정은 비밀번호를 바꿀 수 없어요.",
    [ERROR_CODE.TOO_MANY_LOGIN_ATTEMPTS]: "로그인을 5번 연속 실패해 10분 동안 로그인할 수 없어요. 잠시 후 다시 시도해 주세요.",
    // 화면마다 뜻이 달라서 기본은 일반 문구 (리뷰: REVIEW_ERRORS, 상품 등록·수정: PRODUCT_CREATE/UPDATED_ERRORS)
    [ERROR_CODE.ACCESS_DENIED]: "권한이 없어요.",
    [ERROR_CODE.PRODUCT_NOT_FOUND]: "상품을 찾을 수 없어요.",
    [ERROR_CODE.UNSUPPORTED_IMAGE_TYPE]: "jpg·png·webp 사진만 올릴 수 있어요.",
    [ERROR_CODE.IMAGE_SIZE_EXCEEDED]: "사진은 장당 5MB까지 올릴 수 있어요.",
    [ERROR_CODE.REVIEW_NOT_FOUND]: "이미 삭제된 리뷰예요.",
    [ERROR_CODE.NOT_REVIEW_WRITER]: "본인이 쓴 리뷰만 수정·삭제할 수 있어요.",
    [ERROR_CODE.REVIEW_IMAGE_NOT_FOUND]: "이미 삭제된 사진이에요.",
    [ERROR_CODE.MEMBER_NOT_FOUND]: "회원 정보를 찾을 수 없어요. 다시 로그인해 주세요.",
    [ERROR_CODE.NICKNAME_DUPLICATED]: "이미 사용 중인 닉네임이에요.",
    [ERROR_CODE.PASSWORD_MISMATCH]: "현재 비밀번호가 일치하지 않아요.",
    [ERROR_CODE.ADMIN_CANNOT_WITHDRAW]: "관리자 계정은 탈퇴할 수 없어요.",
    [ERROR_CODE.EXTERNAL_NOT_FOUND]: "외부 상품을 찾을 수 없거나 가져올 수 없는 상품이에요. (실물 음반·이미지가 있는 상품만)",
    [ERROR_CODE.EXTERNAL_TOO_MANY_REQUESTS]: "외부 상품 검색 요청이 너무 많아요. 1분 뒤 다시 시도해 주세요.",
    [ERROR_CODE.EXTERNAL_UPSTREAM_ERROR]: "외부 상품 서비스와 통신하지 못했어요. 잠시 후 다시 시도해 주세요.",
    [ERROR_CODE.EXTERNAL_NOT_CONFIGURED]: "외부 상품 서비스 설정 오류로 조회할 수 없어요. (서버 DISCOGS_TOKEN 확인)",
    [ERROR_CODE.EXTERNAL_ALREADY_IMPORTED]: "이미 가져온 외부 상품이에요.",
    // COMMON_001은 백엔드 message에 "필드: 이유"가 담겨 오므로 그대로 보여줌
};

// 코드가 없을 때 HTTP 상태로 고르는 문구
const STATUS_MESSAGES: Record<number, string> = {
    400: "입력값을 다시 확인해 주세요.",
    401: "로그인이 필요해요.",
    403: "권한이 없어요.",
    404: "대상을 찾을 수 없어요.",
    409: "이미 처리된 요청이에요.",
    429: "요청이 너무 많아요. 잠시 후 다시 시도해 주세요.",
};

// COMMON_001 message: 칸마다 "필드: 이유"를 " / "로 이어 붙임 (백엔드 GlobalExceptionHandler.FIELD_ERROR_DELIMITER)
//   예: "content: 리뷰 내용을 입력해 주세요. / rating: 평점은 1~5 사이로…"
const FIELD_ERROR_DELIMITER = " / ";
const FIELD_PREFIX = /^([\w.[\]]+): /;

// → 영어 필드명은 빼고 "리뷰 내용을 입력해 주세요. / 평점은 1~5 사이로…"
function formatInvalidInput(message: string) {
    return message
        .split(FIELD_ERROR_DELIMITER)
        .map((part) => part.replace(FIELD_PREFIX, ""))
        .join(FIELD_ERROR_DELIMITER);
}

// COMMON_001을 입력칸별로 나눔: { nickname: "닉네임은 1~20자로…", phone: "전화번호 형식이…" }
// 필드명이 없는 부분(예: 파라미터 검증)은 "" 키로 모음
export function getFieldErrors(error: unknown): Record<string, string> {
    if (!(error instanceof ApiError) || error.code !== ERROR_CODE.INVALID_INPUT) return {};
    const result: Record<string, string> = {};
    for (const part of error.message.split(FIELD_ERROR_DELIMITER)) {
        const m = part.match(FIELD_PREFIX);
        const key = m ? m[1] : "";
        const text = m ? part.slice(m[0].length) : part;
        result[key] = result[key] ? `${result[key]} / ${text}` : text;
    }
    return result;
}

// overrides: 같은 코드라도 화면마다 문구가 다를 때 (예: AUTH_004 → 상품 등록에서는 "관리자만…")
export function getErrorMessage(error: unknown, overrides: Record<string, string> = {}): string {
    if (error instanceof ApiError) {
        if (overrides[error.code]) return overrides[error.code];
        if (error.code === ERROR_CODE.INVALID_INPUT) return formatInvalidInput(error.message);
        return ERROR_MESSAGES[error.code] ?? (error.code ? error.message : (STATUS_MESSAGES[error.status] ?? error.message));
    }
    return "서버에 연결할 수 없어요. 잠시 후 다시 시도해 주세요.";
}

// 로그인 토큰 (Authorization: Bearer xxx)
// 로그인(Login 화면)·소셜 로그인 뒤 "accessToken"·"refreshToken"으로 저장하면 요청에 자동으로 붙음
// "로그인 상태 유지"를 체크했으면 localStorage(브라우저를 닫아도 남음), 아니면 sessionStorage(이 탭을 닫으면 사라짐)
// 읽을 때는 둘 다 확인한다 (sessionStorage 먼저)
const TOKEN_KEY = "accessToken";
const REFRESH_KEY = "refreshToken";
function readToken(key: string): string | null {
    try {
        return sessionStorage.getItem(key) ?? localStorage.getItem(key);
    } catch {
        return null;
    }
}
export function getAccessToken(): string | null {
    return readToken(TOKEN_KEY);
}
export function getRefreshToken(): string | null {
    return readToken(REFRESH_KEY);
}
// 지금 토큰이 localStorage(로그인 상태 유지)에 있는지: 재발급한 토큰을 같은 곳에 저장할 때 씀
function isRemembered(): boolean {
    try {
        return sessionStorage.getItem(REFRESH_KEY) === null && localStorage.getItem(REFRESH_KEY) !== null;
    } catch {
        return false;
    }
}
// JWT 만료 시각(ms). 읽을 수 없으면 null
function tokenExpiresAt(token: string | null): number | null {
    if (!token) return null;
    try {
        const payload = token.split(".")[1].replace(/-/g, "+").replace(/_/g, "/");
        const { exp } = JSON.parse(atob(payload)) as { exp?: number };
        return typeof exp === "number" ? exp * 1000 : null;
    } catch {
        return null;
    }
}
// 로그인 상태로 볼 수 있는지: Access Token이 살아 있거나, 만료됐어도 Refresh Token이 살아 있으면 true
// (Access는 15분이라 잠깐 쉬면 만료되지만 다음 요청 때 자동 재발급되므로 로그인 상태로 보여 줌. 화면 표시용)
export function hasValidSession(): boolean {
    const now = Date.now();
    const accessExp = tokenExpiresAt(getAccessToken());
    if (getAccessToken() && (accessExp === null || accessExp > now)) return true;
    const refreshExp = tokenExpiresAt(getRefreshToken());
    return refreshExp !== null && refreshExp > now;
}

// 예시 데이터(mock) 모드에서 "나"로 보는 회원 id (로그인 화면이 없어서 토큰 없이도 내 리뷰 수정·삭제를 확인할 수 있게)
export const MOCK_MY_MEMBER_ID = 1;

// 로그인한 회원 id: 토큰(JWT)의 sub 값 (백엔드가 memberId를 넣어 줌). 로그인 안 했으면 null
// 화면에서 "내 리뷰"인지 가려 수정·삭제 버튼을 보여줄 때만 씀 (실제 권한 확인은 백엔드가 함)
// mock 모드이고 토큰이 없으면 MOCK_MY_MEMBER_ID
export function getMyMemberId(): number | null {
    const token = getAccessToken();
    if (!token) return USE_MOCK ? MOCK_MY_MEMBER_ID : null;
    try {
        const payload = token.split(".")[1].replace(/-/g, "+").replace(/_/g, "/");
        const { sub } = JSON.parse(atob(payload)) as { sub?: string };
        const id = Number(sub);
        return Number.isFinite(id) ? id : null;
    } catch {
        return null;
    }
}

// 관리자 토큰인지: 토큰(JWT)의 role이 ADMIN이고 아직 만료 전이면 true
// 관리자 전용 버튼(상품 관리 등)을 보여 줄지만 정함 (실제 권한 확인은 백엔드가 함, 만료면 버튼을 숨김)
// mock 모드에서 토큰이 없으면 관리자 화면을 둘러볼 수 있게 true
export function isAdminSession(): boolean {
    const token = getAccessToken();
    if (!token) return USE_MOCK;
    try {
        const payload = token.split(".")[1].replace(/-/g, "+").replace(/_/g, "/");
        const { role } = JSON.parse(atob(payload)) as { role?: string };
        // Access가 만료됐어도 Refresh가 살아 있으면 다음 요청 때 재발급되므로 버튼은 그대로 보여 줌
        return role === "ADMIN" && hasValidSession();
    } catch {
        return false;
    }
}

export function isAbortError(error: unknown) {
    return error instanceof DOMException && error.name === "AbortError";
}

type QueryParams = Record<string, string | number | boolean | undefined | null>;

// 로그아웃·비밀번호 변경·탈퇴 뒤: 두 토큰 모두 삭제 (frontend-auth-guide 5장)
// 지운 뒤 AUTH_CHANGED_EVENT를 보내 상단 메뉴의 로그인 표시(useIsLoggedIn)를 바로 바꿈
export const AUTH_CHANGED_EVENT = "auth-changed";
// 로그인 성공 뒤: 두 토큰 저장 + AUTH_CHANGED_EVENT로 상단 메뉴의 로그인 표시를 바로 바꿈
// rememberMe(로그인 상태 유지)면 localStorage, 아니면 sessionStorage. 반대쪽에 남은 예전 토큰은 지움
export function saveTokens(accessToken: string, refreshToken: string, rememberMe = false) {
    try {
        const keep = rememberMe ? localStorage : sessionStorage;
        const other = rememberMe ? sessionStorage : localStorage;
        other.removeItem(TOKEN_KEY);
        other.removeItem(REFRESH_KEY);
        keep.setItem(TOKEN_KEY, accessToken);
        keep.setItem(REFRESH_KEY, refreshToken);
    } catch {
        // 저장소를 못 쓰는 환경이면 로그인 상태를 유지할 수 없음
    }
    window.dispatchEvent(new Event(AUTH_CHANGED_EVENT));
}

// 로그인이 필요하다는 응답인지 (토큰 없음·만료·잘못된 토큰 → 로그인 화면으로 보냄)
export function isLoginRequiredError(error: unknown): boolean {
    return error instanceof ApiError && error.status === 401;
}

export function clearTokens() {
    try {
        for (const storage of [localStorage, sessionStorage]) {
            storage.removeItem(TOKEN_KEY);
            storage.removeItem(REFRESH_KEY);
        }
    } catch {
        // 저장소를 못 쓰는 환경이면 지울 것도 없음
    }
    window.dispatchEvent(new Event(AUTH_CHANGED_EVENT));
}

// ===== Access Token 자동 재발급 =====
// 토큰을 붙인 요청이 401 AUTH_002(토큰 만료)면 /api/auth/reissue를 한 번 부르고 원래 요청을 다시 보냄
// - 같은 탭에서 여러 요청이 동시에 만료돼도 재발급은 한 번만 (reissuing 공유)
// - 다른 탭이 먼저 재발급해 내 Refresh Token이 이미 쓰였으면, 저장소에 새로 저장된 토큰으로 다시 시도
// - 재발급 실패 또는 401 AUTH_003(잘못된 토큰): 토큰을 지우고 로그인 화면(/login?redirect=지금주소)으로
// - 통신 오류로 재발급을 못 하면 토큰은 그대로 두고 원래 401을 돌려줌
// 로그인·재발급·로그아웃·소셜 로그인 요청은 대상이 아님
const NO_REISSUE_PATHS = ["/api/auth/login", "/api/auth/reissue", "/api/auth/logout", "/api/auth/social/"];
type ReissueResult = "ok" | "failed" | "network";
let reissuing: Promise<ReissueResult> | null = null;

function reissueTokens(): Promise<ReissueResult> {
    if (!reissuing) {
        reissuing = (async (): Promise<ReissueResult> => {
            const refreshToken = getRefreshToken();
            if (!refreshToken) return "failed";
            const remember = isRemembered();
            try {
                const res = await fetch(`${API_BASE_URL}/api/auth/reissue`, {
                    method: "POST",
                    headers: { "Content-Type": "application/json" },
                    body: JSON.stringify({ refreshToken }),
                });
                const json = (await res.json().catch(() => null)) as Partial<ApiResponse<{ accessToken: string; refreshToken: string }>> | null;
                if (res.ok && json?.success !== false && json?.data?.accessToken && json.data.refreshToken) {
                    saveTokens(json.data.accessToken, json.data.refreshToken, remember);
                    return "ok";
                }
            } catch {
                return "network";
            }
            const latest = getRefreshToken();
            return latest !== null && latest !== refreshToken ? "ok" : "failed";
        })().finally(() => {
            reissuing = null;
        });
    }
    return reissuing;
}

function goLoginAfterSessionEnd() {
    clearTokens();
    const { pathname, search } = window.location;
    if (pathname === "/login") return;
    window.location.assign(`/login?redirect=${encodeURIComponent(pathname + search)}`);
}

// withToken: 로그인 토큰을 붙일지. 401 AUTH_002면 재발급 후 한 번만 다시 보냄
async function fetchWithAuth(path: string, init: RequestInit, withToken: boolean): Promise<Response> {
    const send = () => {
        const token = withToken ? getAccessToken() : null;
        const headers = new Headers(init.headers);
        if (token) headers.set("Authorization", `Bearer ${token}`);
        return { token, response: fetch(`${API_BASE_URL}${path}`, { ...init, headers }) };
    };
    const first = send();
    const res = await first.response;
    if (res.status !== 401 || !first.token || NO_REISSUE_PATHS.some((p) => path.startsWith(p))) return res;

    const code = ((await res.clone().json().catch(() => null)) as { code?: string } | null)?.code;
    if (code === ERROR_CODE.TOKEN_EXPIRED) {
        const result = await reissueTokens();
        if (result === "ok") return send().response;
        if (result === "network") return res;
        goLoginAfterSessionEnd();
    } else if (code === ERROR_CODE.TOKEN_INVALID) {
        goLoginAfterSessionEnd();
    }
    return res;
}

// GET 요청: 값이 비어 있는 파라미터는 보내지 않고, 응답 { success, code, message, data } 에서 data만 돌려줌
// auth: true면 로그인 토큰을 붙임 (내 정보처럼 로그인이 필요한 조회). 공개 조회는 붙이지 않음
export async function apiGet<T>(path: string, params: QueryParams = {}, signal?: AbortSignal, options: { auth?: boolean } = {}): Promise<T> {
    const query = new URLSearchParams();
    for (const [key, value] of Object.entries(params)) {
        if (value !== undefined && value !== null && value !== "") query.set(key, String(value));
    }
    const qs = query.toString();

    const res = await fetchWithAuth(`${path}${qs ? `?${qs}` : ""}`, { signal }, options.auth === true);
    // 에러 본문이 JSON이 아니어도 status로 처리할 수 있게 함
    const body = (await res.json().catch(() => null)) as Partial<ApiResponse<T>> | null;

    // HTTP 에러이거나, 200이어도 success=false 면 실패로 처리
    if (!res.ok || !body || body.success === false) {
        throw new ApiError(res.status, body?.code ?? "", body?.message ?? `요청에 실패했어요. (${res.status})`, body?.data ?? undefined);
    }
    return body.data as T;
}

// POST·PUT·PATCH·DELETE 요청 (JSON 본문, 로그인 토큰이 있으면 같이 보냄). 응답 처리는 apiGet과 같음
// 성공은 200/201 모두 res.ok 로 처리
async function apiSend<T>(method: "POST" | "PUT" | "PATCH" | "DELETE", path: string, body?: unknown, signal?: AbortSignal): Promise<T> {
    const res = await fetchWithAuth(path, {
        method,
        headers: body !== undefined ? { "Content-Type": "application/json" } : {},
        body: body !== undefined ? JSON.stringify(body) : undefined,
        signal,
    }, true);
    const json = (await res.json().catch(() => null)) as Partial<ApiResponse<T>> | null;
    if (!res.ok || !json || json.success === false) {
        throw new ApiError(res.status, json?.code ?? "", json?.message ?? `요청에 실패했어요. (${res.status})`, json?.data ?? undefined);
    }
    return json.data as T;
}

// 파일 업로드 (multipart/form-data). Content-Type은 브라우저가 boundary와 함께 넣으므로 직접 지정하지 않음
export async function apiPostForm<T>(path: string, form: FormData, signal?: AbortSignal): Promise<T> {
    const res = await fetchWithAuth(path, { method: "POST", body: form, signal }, true);
    const json = (await res.json().catch(() => null)) as Partial<ApiResponse<T>> | null;
    if (!res.ok || !json || json.success === false) {
        throw new ApiError(res.status, json?.code ?? "", json?.message ?? `요청에 실패했어요. (${res.status})`, json?.data ?? undefined);
    }
    return json.data as T;
}

export const apiPost =<T>(path: string, body: unknown, signal?: AbortSignal) => apiSend<T>("POST", path, body, signal);
export const apiPut = <T>(path: string, body: unknown, signal?: AbortSignal) => apiSend<T>("PUT", path, body, signal);
export const apiPatch = <T>(path: string, body: unknown, signal?: AbortSignal) => apiSend<T>("PATCH", path, body, signal);
// body: 회원 탈퇴처럼 DELETE에 JSON 본문이 필요할 때 (fetch는 DELETE에도 body를 그대로 보냄)
export const apiDelete = <T>(path: string, body?: unknown, signal?: AbortSignal) => apiSend<T>("DELETE", path, body, signal);

// 백엔드 공통 응답: 실제 내용은 data 안에 있음
export type ApiResponse<T> = {
    success: boolean;
    code: string;
    message: string;
    data: T;
};
