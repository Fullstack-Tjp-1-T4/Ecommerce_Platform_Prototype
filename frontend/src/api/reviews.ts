import { apiDelete, apiGet, apiPatch, apiPost, apiPostForm, ApiError, ERROR_CODE, MOCK_MY_MEMBER_ID, USE_MOCK } from "./client";
import { checkProductImage, toPage, type Page } from "./products";

// ---------------- 타입 ----------------
// 리뷰 사진 한 장 (백엔드 ReviewImageResponse 기준)
export type ReviewImage = {
    imageId: number;   // 사진 삭제 DELETE /api/reviews/{reviewId}/images/{imageId}에 씀
    imageUrl: string;  // "/uploads/reviews/..." 상대 주소 → SafeImage·resolveImageUrl로 씀
    sortOrder: number; // 1부터, 작을수록 앞 (지워도 남은 사진 번호는 그대로)
};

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
    // 배송비 절감액 (0보다 크면 ReviewList에 "배송비 ₩N 절감 인증" 표시, 주문 상품을 못 찾으면 null)
    savingAmount?: number | null;
    imageUrls?: string[];        // 사진 주소 (images와 같은 순서, 없으면 [])
    images?: ReviewImage[];      // 사진 목록 (imageId 포함)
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


// 마이페이지 참여 내역도 이 값이 켜져 있으면 예시 주문을 씀 (예시 리뷰의 orderItemId가 예시 주문을 가리킴)
export const MOCK_MY_REVIEWS = USE_MOCK || import.meta.env.VITE_MOCK_MY_REVIEWS === "true";

// 어느 화면에서 부르는지: 상품 상세 리뷰 목록(product) / 마이페이지 작성한 리뷰(myPage)
export type ReviewCaller = "product" | "myPage";
const shouldMockFor = (from: ReviewCaller) => USE_MOCK || (from === "myPage" && MOCK_MY_REVIEWS);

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
export async function updateReview(reviewId: number, req: ReviewUpdateRequest, from: ReviewCaller = "product"): Promise<ReviewItem | null> {
    if (shouldMockFor(from)) return mockUpdateReview(reviewId, req);
    return apiPatch<ReviewItem>(`/api/reviews/${reviewId}`, req);
}

// DELETE /api/reviews/{reviewId} (본인만) → 200
// 실패: 401 / 403 AUTH_004·REVIEW_004 / 404 REVIEW_001
export async function deleteReview(reviewId: number, from: ReviewCaller = "product"): Promise<void> {
    if (shouldMockFor(from)) return mockDeleteReview(reviewId);
    await apiDelete<null>(`/api/reviews/${reviewId}`);
}

// POST /api/reviews (USER만) → 201 + data: reviewId
// 실패:
//   400 COMMON_001 입력값 오류 / 400 REVIEW_003 구매 확정된 본인 주문 상품이 아님
//   401 AUTH_002·003·005 로그인 문제 / 403 AUTH_004 일반 회원이 아님
//   404 PRODUCT_001 상품 없음 / 409 REVIEW_002 이미 리뷰를 쓴 주문 상품

export async function createReview(req: ReviewCreateRequest, from: ReviewCaller = "product"): Promise<number> {
    if (shouldMockFor(from)) return mockCreateReview(req);
    return apiPost<number>("/api/reviews", req);
}

// ---------------- 리뷰 사진 ----------------
// 백엔드 제한과 같은 값: 리뷰당 5장(이미 있는 사진 + 새 사진), jpg·jpeg·png·webp, 장당 5MB
export const REVIEW_IMAGE_MAX_COUNT = 5;
export const REVIEW_IMAGE_ACCEPT = "image/jpeg,image/png,image/webp";
// 올릴 수 없는 사진이면 이유, 괜찮으면 null (상품 사진과 규칙이 같음)
export const checkReviewImage = checkProductImage;

// POST /api/reviews/{reviewId}/images (본인 리뷰, multipart files) → 200 + data: 그 리뷰의 사진 전체 목록 (sortOrder 순)
// 기존 사진 뒤에 붙고, 하나라도 잘못되면 아무것도 저장 안 됨
// 실패: 400 PRODUCT_002 형식 · PRODUCT_003 크기 · COMMON_001 파일 없음/5장 초과 / 401 / 403 REVIEW_004·AUTH_004 / 404 REVIEW_001
export async function uploadReviewImages(reviewId: number, files: File[], from: ReviewCaller = "myPage"): Promise<ReviewImage[]> {
    if (shouldMockFor(from)) return mockUploadReviewImages(reviewId, files);
    const form = new FormData();
    files.forEach((f) => form.append("files", f));
    return apiPostForm<ReviewImage[]>(`/api/reviews/${reviewId}/images`, form);
}

// DELETE /api/reviews/{reviewId}/images/{imageId} (본인 리뷰) → 200 + data: 남은 사진 목록 (sortOrder 순)
// 실패: 401 / 403 REVIEW_004·AUTH_004 / 404 REVIEW_001 리뷰 없음·REVIEW_005 사진 없음
export async function deleteReviewImage(reviewId: number, imageId: number, from: ReviewCaller = "myPage"): Promise<ReviewImage[]> {
    if (shouldMockFor(from)) return mockDeleteReviewImage(reviewId, imageId);
    return apiDelete<ReviewImage[]>(`/api/reviews/${reviewId}/images/${imageId}`);
}

// ---------------- 내 리뷰 목록 ----------------
// 백엔드 MyReviewResponse 기준
export type MyReview = {
    reviewId: number;
    orderItemId: number; // 어느 주문 상품의 리뷰인지 (마이페이지 주문과 연결)
    productId: number;
    productName?: string;
    thumbnailUrl?: string | null;
    savingAmount?: number | null; // 배송비 절감액 (주문 응답의 savingAmount와 같은 값, 주문 상품을 못 찾으면 null)
    rating: number;
    content: string;
    createdAt: string;
    updatedAt: string;
    imageUrls?: string[];
    images?: ReviewImage[]; // 수정 화면에서 지울 사진을 고를 때 씀
};

// 마이페이지는 주문마다 "리뷰 작성 여부"를 이 목록으로 정하므로, 페이지를 나누지 않고 한 번에 불러옴 (백엔드 최대 100)
export const MY_REVIEW_PAGE_SIZE = 100;

// GET /api/reviews/me (USER만) → 200 + data: PageResponse<MyReviewResponse>, 최신순(id 내림차순) 고정
// 실패: 401 AUTH_002·003·005 / 403 AUTH_004 일반 회원이 아님
export async function fetchMyReviews(signal?: AbortSignal): Promise<MyReview[]> {
    if (MOCK_MY_REVIEWS) return mockFetchMyReviews();
    const data = await apiGet<Page<MyReview> | MyReview[]>(
        "/api/reviews/me",
        { page: 0, size: MY_REVIEW_PAGE_SIZE },
        signal,
        { auth: true }
    );
    return toPage(data).content;
}

// "2026-11-20T10:00:00" → "2026.11.20"
export function formatDate(iso: string | null | undefined) {
    return iso ? iso.slice(0, 10).replace(/-/g, ".") : "";
}

// ---------------- 예시 데이터 (백엔드 연결 전) ----------------
// orderItemId: 내 리뷰(memberId = MOCK_MY_MEMBER_ID)만 씀. 1번 리뷰 = 마이페이지 예시 주문 3번(구매 확정)의 리뷰
const mockReviews: (ReviewItem & { orderItemId?: number })[] = [
    {
        reviewId: 1, orderItemId: 3, productId: 1, memberId: 1, nickname: "구매자 닉네임", rating: 5, savingAmount: 28500,
        images: [{ imageId: 1, imageUrl: "", sortOrder: 1 }, { imageId: 2, imageUrl: "", sortOrder: 2 }],
        createdAt: "2026-11-20T10:00:00", updatedAt: "2026-11-20T10:00:00",
        content: "택배 상자가 단단히 포장되어 왔고, 합배송 덕분에 배송비를 많이 아꼈어요.\n배송도 예상보다 빨랐어요.",
    },
    {
        reviewId: 2, productId: 1, memberId: 2, nickname: "구매자 닉네임", rating: 5, savingAmount: 28500,
        images: [{ imageId: 3, imageUrl: "", sortOrder: 1 }, { imageId: 4, imageUrl: "", sortOrder: 2 }],
        createdAt: "2026-11-18T10:00:00", updatedAt: "2026-11-18T10:00:00",
        content: "공동구매라 걱정했는데 상태도 좋고 배송비 부담이 확 줄었어요.",
    },
];

// 처음부터 있던 예시 리뷰(1·2번)는 모든 상품에 보이고, 새로 쓴 리뷰는 그 상품에만 보임 (새로고침하면 사라짐)
const MOCK_SEED_COUNT = mockReviews.length;
const isVisibleMock = (r: ReviewItem, productId: number) => r.reviewId <= MOCK_SEED_COUNT || r.productId === productId;

async function mockFetchReviews(productId: number, page: number): Promise<Page<ReviewItem>> {
    await mockDelay();
    const list = mockReviews.filter((r) => isVisibleMock(r, productId)).sort((a, b) => b.reviewId - a.reviewId).map(withImageUrls);
    return { content: page === 0 ? list : [], totalElements: list.length, totalPages: 1, page, size: REVIEW_PAGE_SIZE, hasNext: false };
}

// 등록: 내 리뷰(memberId = MOCK_MY_MEMBER_ID)로 목록에 추가 → 상품 상세에서 수정·삭제 버튼이 보임
let mockReviewId = 100;
async function mockCreateReview(req: ReviewCreateRequest): Promise<number> {
    await mockDelay(300);
    const now = new Date().toISOString().slice(0, 19);
    const reviewId = ++mockReviewId;
    mockReviews.push({
        reviewId, orderItemId: req.orderItemId, productId: req.productId, memberId: MOCK_MY_MEMBER_ID, nickname: "나",
        rating: req.rating, content: req.content, createdAt: now, updatedAt: now, images: [],
    });
    return reviewId;
}

// 내 리뷰 목록: 내가 쓴 것(memberId = MOCK_MY_MEMBER_ID) 중 주문 상품이 있는 것만, 최신순
async function mockFetchMyReviews(): Promise<MyReview[]> {
    await mockDelay();
    return mockReviews
        .filter((r) => r.memberId === MOCK_MY_MEMBER_ID && r.orderItemId !== undefined)
        .sort((a, b) => b.reviewId - a.reviewId)
        .map((r) => ({
            reviewId: r.reviewId, orderItemId: r.orderItemId!, productId: r.productId,
            rating: r.rating, content: r.content, createdAt: r.createdAt, updatedAt: r.updatedAt,
            ...withImageUrls({ images: r.images }),
        }));
}

// 수정·삭제: 없는 리뷰면 백엔드처럼 404 REVIEW_001
function findMockReview(reviewId: number) {
    const review = mockReviews.find((r) => r.reviewId === reviewId);
    if (!review) throw new ApiError(404, ERROR_CODE.REVIEW_NOT_FOUND, "리뷰를 찾을 수 없습니다.");
    return review;
}

async function mockUpdateReview(reviewId: number, req: ReviewUpdateRequest): Promise<ReviewItem> {
    await mockDelay(300);
    const review = findMockReview(reviewId);
    Object.assign(review, req, { updatedAt: new Date().toISOString().slice(0, 19) });
    return withImageUrls({ ...review });
}

async function mockDeleteReview(reviewId: number): Promise<void> {
    await mockDelay(300);
    mockReviews.splice(mockReviews.indexOf(findMockReview(reviewId)), 1);
}

// 백엔드처럼 imageUrls는 images와 같은 순서의 주소 목록
function withImageUrls<T extends { images?: ReviewImage[] }>(r: T): T & { imageUrls: string[]; images: ReviewImage[] } {
    const images = [...(r.images ?? [])];
    return { ...r, images, imageUrls: images.map((i) => i.imageUrl) };
}

// 사진 업로드·삭제: 미리보기 주소(blob:)를 사진 주소로 씀 (새로고침하면 사라짐)
let mockImageId = 100;
async function mockUploadReviewImages(reviewId: number, files: File[]): Promise<ReviewImage[]> {
    await mockDelay(300);
    const review = findMockReview(reviewId);
    const images = review.images ?? [];
    if (files.length === 0 || images.length + files.length > REVIEW_IMAGE_MAX_COUNT) {
        throw new ApiError(400, ERROR_CODE.INVALID_INPUT, `files: 리뷰 사진은 ${REVIEW_IMAGE_MAX_COUNT}장까지 올릴 수 있습니다. (지금 ${images.length}장)`);
    }
    let order = images.reduce((max, i) => Math.max(max, i.sortOrder), 0);
    review.images = [...images, ...files.map((f) => ({ imageId: ++mockImageId, imageUrl: URL.createObjectURL(f), sortOrder: ++order }))];
    return [...review.images];
}

async function mockDeleteReviewImage(reviewId: number, imageId: number): Promise<ReviewImage[]> {
    await mockDelay(200);
    const review = findMockReview(reviewId);
    if (!review.images?.some((i) => i.imageId === imageId)) {
        throw new ApiError(404, ERROR_CODE.REVIEW_IMAGE_NOT_FOUND, "리뷰 사진을 찾을 수 없습니다.");
    }
    review.images = review.images.filter((i) => i.imageId !== imageId);
    return [...review.images];
}

function mockDelay(ms = 200) {
    return new Promise((r) => setTimeout(r, ms));
}
