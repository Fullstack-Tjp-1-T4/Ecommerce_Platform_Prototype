import { apiDelete, apiGet, apiPatch, ApiError, ERROR_CODE, MOCK_MY_MEMBER_ID, USE_MOCK } from "./client";

// 회원 API (백엔드 MemberController /api/members) — 로그아웃은 다른 팀원 담당
// 모두 로그인 필요 → 401 AUTH_002(만료) / AUTH_003(잘못된 토큰, 이미 탈퇴·로그아웃한 토큰 포함) / AUTH_005(토큰 없음)

// ---------------- 타입 ----------------
// 백엔드 MemberResponse 기준
export type Role = "USER" | "ADMIN";

export type MemberInfo = {
    memberId: number;
    email: string;
    name: string;
    nickname: string;
    phone: string | null;
    role: Role;
    deleted: boolean;
    createdAt: string;
};

// 백엔드 MemberUpdateRequest: nickname, phone 중 바꿀 값만 보냄 (email·role·password는 보내도 안 바뀜)
export type MemberUpdateRequest = {
    nickname?: string;
    phone?: string;
};

// 백엔드 PasswordChangeRequest
export type PasswordChangeRequest = {
    currentPassword: string;
    newPassword: string;
};

// 백엔드 MemberPatterns·MemberUpdateRequest와 같은 규칙 (보내기 전에 화면에서 먼저 확인)
export const NICKNAME_MAX_LENGTH = 20;
export const PHONE_PATTERN = /^01[016789]-?\d{3,4}-?\d{4}$/;
export const PHONE_MESSAGE = "전화번호 형식이 올바르지 않아요. (예: 010-1234-5678)";
export const PASSWORD_PATTERN = /^(?=.*[A-Za-z])(?=.*\d)\S{8,20}$/;
export const PASSWORD_MESSAGE = "비밀번호는 영문과 숫자를 포함해 공백 없이 8~20자로 입력해 주세요.";

// ---------------- API ----------------
// GET /api/members/me → 200 / 401 / 404 MEMBER_002 회원 없음(탈퇴 회원 포함)
export async function fetchMyInfo(signal?: AbortSignal): Promise<MemberInfo> {
    if (USE_MOCK) return mockFetchMyInfo();
    return apiGet<MemberInfo>("/api/members/me", {}, signal, { auth: true });
}

// PATCH /api/members/me → 200 수정 성공(data: 수정된 내 정보)
// 400 COMMON_001 입력값 오류(닉네임 길이, 전화번호 형식) / 401 / 409 MEMBER_003 이미 사용 중인 닉네임
export async function updateMyInfo(req: MemberUpdateRequest): Promise<MemberInfo | null> {
    if (USE_MOCK) return mockUpdateMyInfo(req);
    return apiPatch<MemberInfo | null>("/api/members/me", req);
}

// PATCH /api/members/me/password → 200 변경 성공 (서버가 Refresh Token을 지움 → 다시 로그인 필요)
// 400 MEMBER_004 현재 비밀번호 불일치 / COMMON_001 새 비밀번호 규칙 위반 / 401
export async function changePassword(req: PasswordChangeRequest): Promise<void> {
    if (USE_MOCK) return mockChangePassword(req);
    await apiPatch<null>("/api/members/me/password", req);
}

// DELETE /api/members/me { password } → 200 탈퇴 성공 (Refresh 삭제 + 지금 Access 사용 중지 = 로그아웃과 같음)
// 400 MEMBER_004 비밀번호 불일치 / MEMBER_005 관리자 계정은 탈퇴 불가 / COMMON_001 비밀번호 미입력 / 401
// ※ DELETE인데 본문이 있음 → apiDelete(path, body)로 보냄
export async function withdraw(password: string): Promise<void> {
    if (USE_MOCK) return mockWithdraw(password);
    await apiDelete<null>("/api/members/me", { password });
}

// ---------------- 예시 데이터 (백엔드 연결 전) ----------------
// mock 현재 비밀번호: "password123" / "이미있는닉네임"으로 바꾸면 409 MEMBER_003
export const MOCK_PASSWORD_HINT = "password123";
let mockPassword = MOCK_PASSWORD_HINT;
const mockMe: MemberInfo = {
    memberId: MOCK_MY_MEMBER_ID,
    email: "user1@test.com",
    name: "테스트회원",
    nickname: "테스트회원1",
    phone: "010-1234-5678",
    role: "USER",
    deleted: false,
    createdAt: "2026-11-01T10:00:00",
};

function mockDelay(ms = 300) {
    return new Promise<void>((r) => setTimeout(r, ms));
}

async function mockFetchMyInfo(): Promise<MemberInfo> {
    await mockDelay(200);
    if (mockMe.deleted) throw new ApiError(404, ERROR_CODE.MEMBER_NOT_FOUND, "회원을 찾을 수 없습니다.");
    return { ...mockMe };
}

async function mockUpdateMyInfo(req: MemberUpdateRequest): Promise<MemberInfo> {
    await mockDelay();
    if (req.nickname !== undefined && (req.nickname.trim() === "" || req.nickname.length > NICKNAME_MAX_LENGTH)) {
        throw new ApiError(400, ERROR_CODE.INVALID_INPUT, "nickname: 닉네임은 1~20자로 입력해 주세요.");
    }
    if (req.phone !== undefined && !PHONE_PATTERN.test(req.phone)) {
        throw new ApiError(400, ERROR_CODE.INVALID_INPUT, `phone: ${PHONE_MESSAGE}`);
    }
    if (req.nickname === "이미있는닉네임") {
        throw new ApiError(409, ERROR_CODE.NICKNAME_DUPLICATED, "이미 사용 중인 닉네임입니다.");
    }
    Object.assign(mockMe, req);
    return { ...mockMe };
}

async function mockChangePassword(req: PasswordChangeRequest): Promise<void> {
    await mockDelay();
    if (req.currentPassword !== mockPassword) {
        throw new ApiError(400, ERROR_CODE.PASSWORD_MISMATCH, "현재 비밀번호가 일치하지 않습니다.");
    }
    if (!PASSWORD_PATTERN.test(req.newPassword)) {
        throw new ApiError(400, ERROR_CODE.INVALID_INPUT, `newPassword: ${PASSWORD_MESSAGE}`);
    }
    mockPassword = req.newPassword;
}

async function mockWithdraw(password: string): Promise<void> {
    await mockDelay();
    if (!password) throw new ApiError(400, ERROR_CODE.INVALID_INPUT, "password: 비밀번호를 입력해 주세요.");
    if (mockMe.role === "ADMIN") throw new ApiError(400, ERROR_CODE.ADMIN_CANNOT_WITHDRAW, "관리자 계정은 탈퇴할 수 없습니다.");
    if (password !== mockPassword) throw new ApiError(400, ERROR_CODE.PASSWORD_MISMATCH, "비밀번호가 일치하지 않습니다.");
    // 예시 화면을 계속 확인할 수 있게 실제로 지우지는 않음 (새로고침하면 원래대로)
}
