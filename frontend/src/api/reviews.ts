import { apiDelete, apiGet, apiPatch, apiPost, ERROR_CODE, USE_MOCK } from "./client";
import { toPage, type Page } from "./products";

// ---------------- 타입 ----------------
// 백엔드 ReviewResponse 기준
export type ReviewItem = {
    reviewId: number;
    productId: number;
    memberId: number;
    nickname: string;
    rating: number;              // 1~5
    content: string;
    createdAt: string;
    updatedAt: string;
    // 아래는 아직 백엔드 응답에 없음 (추가되면 화면에 자동 표시)
    imageUrls?: string[];
    savingAmount?: number | null; // 배송비 절감액
};

// 백엔드 ReviewCreateRequest 기준
export type ReviewCreateRequest = {
    orderItemId: number; // 구매 확정한 본인 주문 상품
    productId: number;
    rating: number;      // 1~5
    content: string;     // 1~1000자
};

// 백엔드 ReviewUpdateRequest 기준
export type ReviewUpdateRequest = {
    rating: number;  // 1~5
    content: string; // 1~1000자
};

export const REVIEW_PAGE_SIZE = 20; // 백엔드 기본값

// 리뷰 화면 에러 문구: getErrorMessage(e, REVIEW_ERRORS)
export const REVIEW_ERRORS: Record<string, string> = {
    [ERROR_CODE.ACCESS_DENIED]: "일반 회원만 리뷰를 작성·수정·삭제할 수 있어요.",
};

// ---------------- API ----------------
// GET /api/products/{id}/reviews (비회원 가능) → 200
// 최신순(id 내림차순): 백엔드 기본값이지만 확실히 하려고 sort를 같이 보냄
// 실패: 404 PRODUCT_001 상품 없음
export async function fetchReviews(productId: number, page = 0, signal?: AbortSignal): Promise<Page<ReviewItem>> {
    if (USE_MOCK) return mockFetchReviews(productId, page);
    const data = await apiGet<Page<ReviewItem> | ReviewItem[]>(
        `/api/products/${productId}/reviews`,
        { page, size: REVIEW_PAGE_SIZE, sort: "id,desc" },
        signal
    );
    return toPage(data);
}

// PATCH /api/reviews/{reviewId} (본인만) → 200 + data: 수정된 리뷰
// 실패: 400 COMMON_001 / 401 / 403 AUTH_004·REVIEW_004 / 404 REVIEW_001
export async function updateReview(reviewId: number, req: ReviewUpdateRequest): Promise<ReviewItem | null> {
    if (USE_MOCK) return mockDelay(null);
    return apiPatch<ReviewItem>(`/api/reviews/${reviewId}`, req);
}

// DELETE /api/reviews/{reviewId} (본인만) → 200
// 실패: 401 / 403 AUTH_004·REVIEW_004 / 404 REVIEW_001
export async function deleteReview(reviewId: number): Promise<void> {
    if (USE_MOCK) return mockDelay(undefined);
    await apiDelete<null>(`/api/reviews/${reviewId}`);
}

// POST /api/reviews (USER만) → 201 + data: reviewId
// 실패:
//   400 COMMON_001 입력값 오류 / 400 REVIEW_003 구매 확정된 본인 주문 상품이 아님
//   401 AUTH_002·003·005 로그인 문제 / 403 AUTH_004 일반 회원이 아님
//   404 PRODUCT_001 상품 없음 / 409 REVIEW_002 이미 리뷰를 쓴 주문 상품
export async function createReview(req: ReviewCreateRequest): Promise<number> {
    if (USE_MOCK) return mockCreateReview();
    return apiPost<number>("/api/reviews", req);
}

// "2026-11-20T10:00:00" → "2026.11.20"
export function formatDate(iso: string | null | undefined) {
    return iso ? iso.slice(0, 10).replace(/-/g, ".") : "";
}

// ---------------- 예시 데이터 (백엔드 연결 전) ----------------
const mockReviews: ReviewItem[] = [
    {
        reviewId: 1, productId: 1, memberId: 1, nickname: "구매자 닉네임", rating: 5, savingAmount: 28500, imageUrls: ["", ""],
        createdAt: "2026-11-20T10:00:00", updatedAt: "2026-11-20T10:00:00",
        content: "택배 상자가 단단히 포장되어 왔고, 합배송 덕분에 배송비를 많이 아꼈어요.\n배송도 예상보다 빨랐어요.",
    },
    {
        reviewId: 2, productId: 1, memberId: 2, nickname: "구매자 닉네임", rating: 5, savingAmount: 28500, imageUrls: ["", ""],
        createdAt: "2026-11-18T10:00:00", updatedAt: "2026-11-18T10:00:00",
        content: "공동구매라 걱정했는데 상태도 좋고 배송비 부담이 확 줄었어요.",
    },
];

async function mockFetchReviews(_productId: number, page: number): Promise<Page<ReviewItem>> {
    await new Promise((r) => setTimeout(r, 200));
    return { content: page === 0 ? mockReviews : [], totalElements: mockReviews.length, totalPages: 1, page, size: 20, hasNext: false };
}

// 백엔드 연결 전: 항상 등록 성공으로 처리
let mockReviewId = 100;
async function mockCreateReview(): Promise<number> {
    await new Promise((r) => setTimeout(r, 300));
    return ++mockReviewId;
}

// 백엔드 연결 전: 수정·삭제는 항상 성공으로 처리
async function mockDelay<T>(value: T): Promise<T> {
    await new Promise((r) => setTimeout(r, 300));
    return value;
}
