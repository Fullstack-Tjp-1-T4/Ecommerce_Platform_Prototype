// 백엔드 호출 공통 코드
// .env.local 에 VITE_API_BASE_URL=http://localhost:8080 처럼 넣으면 실제 백엔드를 호출하고,
// 비워두면 각 api 파일의 예시 데이터(mock)로 동작함
export const API_BASE_URL = (import.meta.env.VITE_API_BASE_URL as string | undefined) ?? "";
export const USE_MOCK = !API_BASE_URL;

// 백엔드 에러 응답: { code: "CATEGORY_001", message: "..." }
export class ApiError extends Error {
    status: number;
    code: string;
    constructor(status: number, code: string, message: string) {
        super(message);
        this.name = "ApiError";
        this.status = status;
        this.code = code;
    }
}

// 백엔드 에러 코드
export const ERROR_CODE = {
    CATEGORY_NOT_FOUND: "CATEGORY_001",
    GROUP_BUY_001: "GROUP_BUY_001",
    GROUP_BUY_002: "GROUP_BUY_002",
    GROUP_BUY_TARGET_OVER_LIMIT: "GROUP_BUY_003",  // 목표 인원 > 한정 수량
    GROUP_BUY_NOT_JOINABLE: "GROUP_BUY_004",       // 참여할 수 없는 공동구매
} as const;

// 화면에 보여줄 안내 문구 (없는 코드는 백엔드 message를 그대로 사용)
// GROUP_BUY_001, 002는 의미가 정해지면 여기에 추가
const ERROR_MESSAGES: Record<string, string> = {
    [ERROR_CODE.CATEGORY_NOT_FOUND]: "상품을 찾을 수 없어요. 전체 목록을 보여드릴게요.",
    [ERROR_CODE.GROUP_BUY_TARGET_OVER_LIMIT]: "목표 인원이 한정 수량보다 많아요.",
    [ERROR_CODE.GROUP_BUY_NOT_JOINABLE]: "참여할 수 없는 공동구매예요.",
};

export function getErrorMessage(error: unknown): string {
    if (error instanceof ApiError) return ERROR_MESSAGES[error.code] ?? error.message;
    return "서버에 연결할 수 없어요. 잠시 후 다시 시도해 주세요.";
}

export function isAbortError(error: unknown) {
    return error instanceof DOMException && error.name === "AbortError";
}

type QueryParams = Record<string, string | number | boolean | undefined | null>;

// GET 요청: 값이 비어 있는 파라미터는 보내지 않음
export async function apiGet<T>(path: string, params: QueryParams = {}, signal?: AbortSignal): Promise<T> {
    const query = new URLSearchParams();
    for (const [key, value] of Object.entries(params)) {
        if (value !== undefined && value !== null && value !== "") query.set(key, String(value));
    }
    const qs = query.toString();

    const res = await fetch(`${API_BASE_URL}${path}${qs ? `?${qs}` : ""}`, { signal });
    if (!res.ok) {
        // 에러 본문이 JSON이 아니어도 status로 처리할 수 있게 함
        const body = await res.json().catch(() => ({}));
        throw new ApiError(res.status, body.code ?? "", body.message ?? `요청에 실패했어요. (${res.status})`);
    }
    return res.json();
}
