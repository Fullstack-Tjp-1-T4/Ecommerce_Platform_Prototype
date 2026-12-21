import { apiDelete, apiGet, apiPatch, apiPost, apiPostForm, apiPut, ApiError, ERROR_CODE, resolveImageUrl, USE_MOCK } from "./client";

// ---------------- 타입 ----------------
// ※ 응답 필드 이름은 Swagger(GET /api/products, GET /api/categories)를 보고 맞춰야 함
export type ItemCondition = "NEW" | "USED";
// 최신순(기본) / 모집률순 / 마감 임박순 / 남은 수량순 / 평점순
export type SortBy = "LATEST" | "ACHIEVEMENT_RATE" | "DEADLINE" | "REMAINING" | "RATING";

export type Category = {
    categoryId: number;
    name: string;
};


export type GroupBuyStatus = "OPEN" | "SUCCESS" | "FAILED";

// 공동구매 상세의 배송 단계 (백엔드 ShippingStatus enum)
// NONE(배송 전, 기본값) → 표시 안 함, READY·SHIPPING → 배송중, DELIVERED → 배송완료
export type ShippingStatus = "NONE" | "READY" | "SHIPPING" | "DELIVERED";

export function shippingLabel(status: ShippingStatus | null | undefined): "배송중" | "배송완료" | null {
    if (status === "DELIVERED") return "배송완료";
    if (status === "READY" || status === "SHIPPING") return "배송중";
    return null; // NONE 또는 값 없음 = 아직 배송 전
}

// 마감 시각이 지났는지 (백엔드 스케줄러가 1분마다 마감 처리하므로 그 사이에 OPEN으로 올 수 있음)
export function isPastEnd(endAt: string, now = new Date()) {
    return new Date(endAt).getTime() <= now.getTime();
}

// 목표 인원을 채웠지만 아직 모집 중인지 (상품상세 진행막대 · 마이페이지 참여 내역이 같이 씀)
// 백엔드는 목표를 채워도 바로 닫지 않고, 마감 시각이 지나거나 한정 수량이 다 팔릴 때만 닫음 → 그 전까지는 계속 참여 가능
// 남은 수량을 모르는 곳(참여 내역)은 remainingQuantity를 빼고 부름 (다 팔리면 백엔드가 바로 닫으므로 status로 걸러짐)
export const GOAL_REACHED_TEXT = "목표 달성! 마감 전까지는 참여 가능";

export function isGoalReachedOpen(
    g: { status: GroupBuyStatus; endAt: string; participantCount: number; targetCount: number; remainingQuantity?: number },
    now = new Date()
): boolean {
    return (
        g.status === "OPEN" &&
        !isPastEnd(g.endAt, now) &&
        g.targetCount > 0 &&
        g.participantCount >= g.targetCount &&
        (g.remainingQuantity == null || g.remainingQuantity > 0)
    );
}

// 인원 구간별 1인 배송비 한 줄 (백엔드 ShippingFeeTierResponse) — 10명 미만 / 10~19명 / 20명 이상 세 줄
export type ShippingFeeTier = {
    minParticipants: number;          // 구간 시작 인원
    maxParticipants: number | null;   // 구간 끝 인원 (마지막 구간이면 null)
    shippingFee: number;              // 이 구간의 1인 배송비
};

// 인원 구간별 배송비 응답 값 (백엔드 subin-shipping-tier 브랜치에서 추가 · 아직 없는 백엔드면 undefined → 화면에서 숨김)
//   perPersonShippingFee: 확정 배송비가 있으면 그 값, 아니면 "지금 새로 참여하면" 내는 구간 배송비 (참여 인원 + 1명 기준)
export type ShippingTierInfo = {
    shippingFeeTiers?: ShippingFeeTier[];
    // 배송비가 실제로 내려가는 다음 구간까지 더 필요한 인원 (지금과 같은 배송비 구간은 건너뜀,
    // 예: 12,000/12,000/9,000에 0~19명이면 20명까지 남은 인원. 더 내려갈 구간이 없거나 모집 중이 아니면 null)
    nextTierParticipantsNeeded?: number | null;
    nextTierShippingFee?: number | null;        // 그 구간의 1인 배송비
    finalShippingFee?: number | null;           // 확정 1인 배송비 (목표 달성 마감 때 확정, 그 전·실패면 null)
};

export type GroupBuy = ShippingTierInfo & {
    groupBuyId: number;
    status: GroupBuyStatus;
    itemPrice: number;            // 공동구매가
    perPersonShippingFee: number; // 1인당 배송비 (공동 배송비)
    soloShippingFee: number;      // 개별 구매 배송비
    savedShippingFee: number;     // 배송비 절감액
    savingRate: number;           // 절감률 (%)
    participantCount: number;     // 현재 참여 인원
    targetCount: number;          // 목표 인원
    endAt: string;                // 마감 일시
    achievementRate: number;      // 모집률 (%), 목표 초과 시 100을 넘을 수 있음 (예: 120) → 진행 바 너비는 100으로 제한
    remainingQuantity: number;    // 남은 수량
    // 1인당 최대 구매 수량 (응답에 없으면 undefined → 화면에서 숨김)
    maxPerMember?: number;
    dDay: number;                 // 마감까지 남은 일수 (0 = 오늘 마감, 음수 = 지남)
    originCountry: string | null;       // 원산지 (예: "일본")
    remoteAreaShippable?: boolean;      // 제주·도서산간 배송 가능 (응답에 없으면 가능으로 봄)
    // 배송 단계·배송 완료 시각: 상품 목록·상세 응답에는 없음 (공동구매 상세 GroupBuyDetail에 있음). 예시 데이터에서만 씀
    shippingStatus?: ShippingStatus | null;
    deliveredAt?: string | null;
};

// ---------------- 공동구매 상세 ----------------
// 백엔드 GroupBuyDetailResponse 기준 (GET /api/group-buys/{groupBuyId}, 비회원 가능)
// ※ 상품 카드용 GroupBuy와 달리 dDay가 없음 → groupBuyDday(endAt)로 계산
export type GroupBuyDetail = ShippingTierInfo & {
    groupBuyId: number;
    productId: number;
    productName: string;
    thumbnailUrl: string | null;
    originCountry: string | null;
    itemPrice: number;             // 공동구매가 (1개)
    totalShippingFee: number;      // 해외 배송비 총액
    soloShippingFee: number;       // 혼자 살 때 배송비
    perPersonShippingFee: number;  // 1인당 배송비
    savedShippingFee: number;      // 1인당 절감액
    savingRate: number;            // 절감률 (%)
    targetCount: number;           // 목표 인원
    participantCount: number;      // 참여 인원
    achievementRate: number;       // 달성률 (%), 100을 넘을 수 있음
    maxCount: number;              // 한정 수량
    currentCount: number;          // 팔린 수량
    remainingQuantity: number;     // 남은 수량
    maxPerMember?: number;         // 1인당 최대 구매 수량 (응답에 없으면 undefined)
    startAt: string;               // 모집 시작 일시
    endAt: string;                 // 모집 종료 일시
    status: GroupBuyStatus;
    shippingStatus: ShippingStatus;  // SUCCESS만 NONE → READY → SHIPPING → DELIVERED
    deliveredAt: string | null;      // 배송 완료 시각 (DELIVERED가 되면 기록)
    createdAt: string;
    remoteAreaShippable?: boolean;   // 제주·도서산간 배송 가능 (응답에 없으면 가능으로 봄)
};

// 404 GROUP_BUY_001 공동구매 없음
export async function fetchGroupBuyDetail(groupBuyId: number, signal?: AbortSignal): Promise<GroupBuyDetail> {
    if (USE_MOCK) return mockFetchGroupBuyDetail(groupBuyId);
    return apiGet<GroupBuyDetail>(`/api/group-buys/${groupBuyId}`, {}, signal);
}

// 오늘부터 마감일까지 남은 날 (0 = 오늘 마감, 음수 = 지남). 시각은 빼고 날짜만 비교 (백엔드 dDay와 같은 방식)
export function groupBuyDday(endAt: string, now = new Date()): number {
    const end = new Date(endAt);
    const endDay = Date.UTC(end.getFullYear(), end.getMonth(), end.getDate());
    const today = Date.UTC(now.getFullYear(), now.getMonth(), now.getDate());
    return Math.round((endDay - today) / 86_400_000);
}

// 참여 가능 여부 (백엔드 GroupBuy.isPurchasable 기준 + 남은 수량)
// CLOSED: 모집 성공·실패로 끝남 / ENDED: OPEN이지만 마감 시각 지남 (마감 처리 전 최대 1분)
export type JoinState = "JOINABLE" | "NOT_STARTED" | "ENDED" | "SOLD_OUT" | "CLOSED";

export function groupBuyJoinState(
    g: Pick<GroupBuyDetail, "status" | "startAt" | "endAt" | "remainingQuantity">,
    now = new Date()
): JoinState {
    if (g.status !== "OPEN") return "CLOSED";
    if (now.getTime() < new Date(g.startAt).getTime()) return "NOT_STARTED";
    if (isPastEnd(g.endAt, now)) return "ENDED";
    if (g.remainingQuantity <= 0) return "SOLD_OUT";
    return "JOINABLE";
}

// 배송 뱃지 문구: 목표 달성(SUCCESS)한 공동구매만. "배송중" / "12.08 배송완료" / 없으면 null
// "1인 최대 N개" 문구 (응답에 maxPerMember가 없으면 null → 화면에서 숨김)
export function maxPerMemberText(g: { maxPerMember?: number | null }): string | null {
    return g.maxPerMember != null && g.maxPerMember > 0 ? `1인 최대 ${g.maxPerMember}개` : null;
}

// 한 번에 고를 수 있는 최대 수량: 남은 수량과 1인 최대 수량 중 작은 값 (최소 1)
// ※ 이미 결제한 수량은 화면에서 알 수 없음 → 넘으면 주문·결제 때 백엔드가 409 GROUP_BUY_007
export function maxSelectableQuantity(g: { remainingQuantity: number; maxPerMember?: number | null }): number {
    const limit = g.maxPerMember != null && g.maxPerMember > 0 ? Math.min(g.remainingQuantity, g.maxPerMember) : g.remainingQuantity;
    return Math.max(limit, 1);
}

// 구간 표에서 강조할 줄: 지금 참여 인원이 속한 구간 (0명이면 첫 구간) / 구간이 없으면 -1
export function currentTierIndex(tiers: ShippingFeeTier[], participantCount: number): number {
    const n = Math.max(participantCount, 1);
    return tiers.findIndex((t) => n >= t.minParticipants && (t.maxParticipants == null || n <= t.maxParticipants));
}

// 구간 이름: "10명 미만" / "10~19명" / "20명 이상"
export function tierLabel(t: ShippingFeeTier): string {
    if (t.maxParticipants == null) return `${t.minParticipants}명 이상`;
    if (t.minParticipants <= 1) return `${t.maxParticipants + 1}명 미만`;
    return `${t.minParticipants}~${t.maxParticipants}명`;
}

export function shippingBadgeText(g: Pick<GroupBuyDetail, "status" | "shippingStatus" | "deliveredAt">): string | null {
    if (g.status !== "SUCCESS") return null;
    const label = shippingLabel(g.shippingStatus);
    if (label === "배송완료" && g.deliveredAt) return `${g.deliveredAt.slice(5, 10).replace("-", ".")} 배송완료`;
    return label;
}

// ---------------- 공동구매 회차 ----------------
// 한 상품에 모집 중(OPEN) 공동구매는 1개뿐이고, SUCCESS·FAILED로 끝나면 다시 등록할 수 있음 → groupBuyId 하나가 한 회차
// 백엔드 GroupBuyListResponse 기준 (배송 단계는 없음 → 회차를 눌러 상세에서 봄)
export type GroupBuyRound = {
    groupBuyId: number;
    productId: number;
    productName: string;
    thumbnailUrl: string | null;
    originCountry: string | null;
    itemPrice: number;
    soloShippingFee: number;
    perPersonShippingFee: number;
    savedShippingFee: number;
    savingRate: number;
    targetCount: number;
    participantCount: number;
    achievementRate: number;
    remainingQuantity: number;
    startAt: string;
    endAt: string;
    status: GroupBuyStatus;
};

export const GROUP_BUY_ROUND_SIZE = 20; // 최근 20회차까지

// GET /api/group-buys?productId= (비회원 가능) → 최신 회차부터 (id 내림차순)
// 회차 번호는 백엔드가 주지 않음 → 화면에서 totalElements - index 로 매김 (가장 오래된 회차 = 1차)
export async function fetchGroupBuyRounds(productId: number, signal?: AbortSignal): Promise<Page<GroupBuyRound>> {
    if (USE_MOCK) return mockFetchGroupBuyRounds(productId);
    const data = await apiGet<Page<GroupBuyRound> | GroupBuyRound[]>(
        "/api/group-buys",
        { productId, size: GROUP_BUY_ROUND_SIZE, sort: "id,desc" },
        signal
    );
    return toPage(data);
}

export type ProductSummary = {
    productId: number;
    categoryId: number;
    categoryName: string;
    name: string;
    thumbnailUrl: string | null;
    itemCondition: ItemCondition;
    discontinued: boolean;
    avgRating: number;
    reviewCount: number;
    createdAt: string;
    groupBuy: GroupBuy | null;    // 가장 최근 공동구매 1건, 없으면 null
};

// 페이지 응답 (data 안)
export type Page<T> = {
    content: T[];
    totalElements: number;
    totalPages: number;
    page: number; // 현재 페이지 (0부터)
    size: number;
    hasNext: boolean;
};

export type ProductQuery = {
    keyword?: string;                // 상품명 검색
    categoryId?: string;
    itemCondition?: ItemCondition;   // 신상 NEW / 중고 USED
    discontinued?: boolean;          // 단종 true
    groupBuyStatus?: "OPEN";         // 모집 중만
    originCountry?: string;                // 원산지 (예: 일본)
    shippingRegion?: ShippingRegion; // 배송지 (REMOTE면 제주·도서산간 배송 가능만, DOMESTIC·생략은 전체)
    sortBy?: SortBy;                 // 생략하면 백엔드 기본값 최신순
    page?: number;                   // 0부터
};

// 상품 목록 배송지 필터 (백엔드 ShippingRegion enum)
export type ShippingRegion = "DOMESTIC" | "REMOTE";
// remoteAreaShippable === false 인 공동구매에 보여 줄 안내 (카드·상품 상세·공동구매 상세 공통)
export const REMOTE_AREA_UNAVAILABLE_TEXT = "제주·도서산간 배송 불가";

export const PAGE_SIZE = 12; // 백엔드 기본값

// ---------------- API ----------------
// GET /api/products (로그인 불필요) → 없는 categoryId면 404 CATEGORY_001, 결과가 없으면 빈 목록
export async function fetchProducts(query: ProductQuery, signal?: AbortSignal): Promise<Page<ProductSummary>> {
    if (USE_MOCK) return mockFetchProducts(query);
    // 백엔드 원산지 파라미터 이름은 country
    const { originCountry, ...rest } = query;
    const data = await apiGet<Page<ProductSummary> | ProductSummary[]>("/api/products", { ...rest, country: originCountry }, signal);
    return toPage(data);
}

// 배열로만 내려오는 경우도 Page 형태로 맞춤
export function toPage<T>(data: Page<T> | T[] | null | undefined): Page<T> {
    if (!data) return { content: [], totalElements: 0, totalPages: 0, page: 0, size: 0, hasNext: false };
    return Array.isArray(data)
        ? { content: data, totalElements: data.length, totalPages: 1, page: 0, size: data.length, hasNext: false }
        : { ...data, content: data.content ?? [] };
}

// GET /api/categories (로그인 불필요)
// 카테고리는 거의 안 바뀌므로 한 번 받은 결과를 저장해서 같이 씀
// (한 화면에서 카테고리 바·필터·등록 화면이 각각 불러도 요청은 1번, 실패하면 다음에 다시 요청)
// ※ 새로고침 전까지는 새 카테고리가 안 보임 → 바로 반영해야 하면 clearCategoriesCache() 후 다시 부름
let categoriesCache: Promise<Category[]> | null = null;

export function clearCategoriesCache() {
    categoriesCache = null;
}

export function fetchCategories(signal?: AbortSignal): Promise<Category[]> {
    if (USE_MOCK) return Promise.resolve(mockCategories);
    if (!categoriesCache) {
        categoriesCache = apiGet<Category[]>("/api/categories").catch((e: unknown) => {
            categoriesCache = null;
            throw e;
        });
    }
    return withAbort(categoriesCache, signal);
}

// 원산지 목록 (필터 패널용): 원산지만 주는 API가 없어서 공동구매 목록(GET /api/group-buys)에서 모음
// 원산지는 공동구매에 붙는 값 → 공동구매에 실제로 있는 원산지만 나옴 (가나다순, 중복 제거)
// ※ 한 번에 최대 100건까지만 봄. 공동구매가 아주 많아지면 백엔드에 원산지 목록 API를 따로 두는 게 좋음
const ORIGIN_SCAN_SIZE = 100;
let originCountriesCache: Promise<string[]> | null = null;

export function fetchOriginCountries(signal?: AbortSignal): Promise<string[]> {
    if (USE_MOCK) {
        const names = mockProducts.map((p) => p.groupBuy?.originCountry).filter((c): c is string => !!c);
        return Promise.resolve([...new Set(names)].sort((a, b) => a.localeCompare(b, "ko")));
    }
    if (!originCountriesCache) {
        originCountriesCache = apiGet<Page<{ originCountry: string | null }>>("/api/group-buys", { size: ORIGIN_SCAN_SIZE })
            .then((page) => {
                const names = (page?.content ?? []).map((g) => g.originCountry?.trim()).filter((c): c is string => !!c);
                return [...new Set(names)].sort((a, b) => a.localeCompare(b, "ko"));
            })
            .catch((e: unknown) => {
                originCountriesCache = null;
                throw e;
            });
    }
    return withAbort(originCountriesCache, signal);
}

// 같이 쓰는 요청은 취소하지 않고, 부른 쪽(화면)만 기다리기를 그만둠 (AbortError로 끝남)
function withAbort<T>(promise: Promise<T>, signal?: AbortSignal): Promise<T> {
    if (!signal) return promise;
    if (signal.aborted) return Promise.reject(new DOMException("Aborted", "AbortError"));
    return new Promise<T>((resolve, reject) => {
        const onAbort = () => reject(new DOMException("Aborted", "AbortError"));
        signal.addEventListener("abort", onAbort, { once: true });
        promise.then(
            (v) => {
                signal.removeEventListener("abort", onAbort);
                resolve(v);
            },
            (e: unknown) => {
                signal.removeEventListener("abort", onAbort);
                reject(e);
            }
        );
    });
}

// ---------------- 상품 등록 (관리자) ----------------
export const PRODUCT_CREATE_PATH = "/api/admin/products";

export type ProductCreateRequest = {
    categoryId: number;
    name: string;
    description?: string;
    itemCondition: ItemCondition;   // NEW(신상) / USED(중고)
    thumbnailUrl?: string;          // 업로드 API가 돌려준 주소 그대로 ("/uploads/..." 상대 주소)
    imageUrls?: string[];           // ※ 백엔드에서 안 받음 (요청에서 빠짐) → 등록 후 uploadProductImages()로 올림
    // 단종 여부는 보내지 않음: 등록 시 항상 false, 이후 수정 API의 discontinued로 변경
};

// 등록 화면(ProductForm)이 고른 새 사진을 createProduct에 넘기는 자리
// ProductForm이 저장 직전에 넣고, createProduct가 등록 후 꺼내서 올림 (저장이 끝나면 ProductForm이 비움)
let pendingCreateImages: File[] = [];
export function setPendingProductImages(files: File[]) {
    pendingCreateImages = files;
}

// POST 상품 등록 → 201, data = 생성된 productId
// 사진은 등록 후 POST /api/admin/products/{productId}/images로 따로 올림 (썸네일이 없으면 첫 사진이 썸네일)
// 사진 업로드가 실패해도 상품은 이미 만들어졌으므로 productId를 돌려줌 (다시 눌러 중복 등록되지 않게)
//   → imageUploadFailed: true 로 알려 주면 화면에서 "사진 업로드에 실패했어요" 안내를 띄움
// 400 COMMON_001 입력값 오류(message "필드: 이유") / 403 AUTH_004 관리자만 / 404 CATEGORY_001 없는 카테고리
export const IMAGE_UPLOAD_FAILED_NOTICE = "사진 업로드에 실패했어요. 상품 수정에서 다시 수정해주세요.";

export type ProductCreateResult = { productId: number; imageUploadFailed: boolean };

export async function createProduct(body: ProductCreateRequest, signal?: AbortSignal): Promise<ProductCreateResult> {
    const files = pendingCreateImages;
    pendingCreateImages = [];
    if (USE_MOCK) {
        if (!mockCategories.some((c) => c.categoryId === body.categoryId)) {
            throw new ApiError(404, ERROR_CODE.CATEGORY_NOT_FOUND, "카테고리를 찾을 수 없습니다.");
        }
        // 예시 데이터에도 추가해서 목록·상세에서 바로 보이게 함 (새로고침하면 사라짐)
        const productId = Math.max(...mockProducts.map((p) => p.productId)) + 1;
        mockProducts.push({
            productId, name: body.name, categoryId: body.categoryId,
            categoryName: mockCategories.find((c) => c.categoryId === body.categoryId)?.name ?? "",
            itemCondition: body.itemCondition, discontinued: false,
            thumbnailUrl: body.thumbnailUrl ?? (files[0] ? URL.createObjectURL(files[0]) : null),
            avgRating: 0, reviewCount: 0, createdAt: new Date().toISOString().slice(0, 19), groupBuy: null,
        });
        if (body.description) mockDescriptions.set(productId, body.description);
        saveMockProducts();
        return { productId, imageUploadFailed: false };
    }
    // imageUrls는 백엔드가 받지 않으므로 빼고 보냄
    const payload: Omit<ProductCreateRequest, "imageUrls"> = {
        categoryId: body.categoryId, name: body.name, description: body.description,
        thumbnailUrl: body.thumbnailUrl, itemCondition: body.itemCondition,
    };
    const productId = await apiPost<number>(PRODUCT_CREATE_PATH, payload, signal);
    let imageUploadFailed = false;
    if (files.length > 0) {
        try {
            await uploadProductImages(productId, files, signal);
        } catch {
            imageUploadFailed = true; // 상품은 등록됨 → 화면에서 안내
        }
    }
    return { productId, imageUploadFailed };
}

// 상품 등록 화면 에러 문구: getErrorMessage(e, PRODUCT_CREATE_ERRORS)
// COMMON_001은 여기 없으므로 백엔드 message("필드: 이유")에서 이유만 보여줌
export const PRODUCT_CREATE_ERRORS: Record<string, string> = {
    [ERROR_CODE.ACCESS_DENIED]: "관리자만 상품을 등록할 수 있어요.",
    [ERROR_CODE.CATEGORY_NOT_FOUND]: "존재하지 않는 카테고리예요. 카테고리를 다시 선택해 주세요.",
};

// ---------------- 공동구매 등록 (관리자) ----------------
// POST /api/admin/group-buys → 201, data = 생성된 groupBuyId
// 400 COMMON_001 입력값 오류("필드: 이유") / GROUP_BUY_002 기간 / GROUP_BUY_003 목표 인원 > 한정 수량
//     GROUP_BUY_006 1인당 최대 수량이 floor(한정 수량 ÷ 목표 인원) 초과 / GROUP_BUY_008 구간 배송비 순서
// 403 AUTH_004 관리자만 / 404 PRODUCT_001 상품 없음 / 409 GROUP_BUY_005 이미 모집 중인 공동구매
export const GROUP_BUY_CREATE_PATH = "/api/admin/group-buys";

export type GroupBuyCreateRequest = {
    productId: number;
    originCountry: string;     // 50자 이하
    itemPrice: number;         // 1 이상
    totalShippingFee: number;  // 0 이상 (안내용 총액)
    soloShippingFee: number;   // 0 이상 (혼자 살 때 배송비)
    shippingFeeTier1: number;  // 10명 미만 1인 배송비
    shippingFeeTier2: number;  // 10~19명 (tier1 이하)
    shippingFeeTier3: number;  // 20명 이상 (tier2 이하)
    targetCount: number;       // 2 이상
    maxCount: number;          // 목표 인원 이상
    maxPerMember: number;      // 1 이상, floor(maxCount / targetCount) 이하
    startAt: string;           // "2026-12-10T00:00:00"
    endAt: string;             // 시작보다 뒤, 지금보다 뒤
    remoteAreaShippable?: boolean; // 제주·도서산간 배송 가능 (생략하면 백엔드가 true로 저장)
};

// 1인당 최대 구매 수량의 상한 (백엔드 GroupBuy.maxAllowedPerMember와 같은 계산)
export function maxAllowedPerMember(maxCount: number, targetCount: number): number {
    return targetCount > 0 ? Math.floor(maxCount / targetCount) : 0;
}

// ---------------- 공동구매 등록 추천값 (관리자) ----------------
// GET /api/admin/group-buys/suggestion?productId=&tier= → 200, data = GroupBuySuggestion (저장은 안 함)
//   구간(= 목표 인원 10·20·30)을 고르면 상품 형식·장수·한정·박스세트로 가격·배송비·인원·수량·기간을 계산
//   등록 화면을 미리 채우는 용도 → 그대로 또는 고쳐서 createGroupBuy로 보냄
//   구간 배송비(#41 방식): tier1(10명 미만) = 10명 총액÷10, tier2(10~19명) = 10명 총액÷10, tier3(20명 이상) = 20명 총액÷20
//   (고른 구간과 상관없이 같은 세 값, 예: LP 12,000 / 12,000 / 9,000). 형식 정보가 없는 상품은 그 외(OTHER) 1장으로 계산
// 400 COMMON_001 구간이 10·20·30이 아님 / 403 AUTH_004 관리자만 / 404 PRODUCT_001 상품 없음
export const GROUP_BUY_SUGGESTION_TIERS = [10, 20, 30] as const;
export type GroupBuySuggestionTier = (typeof GROUP_BUY_SUGGESTION_TIERS)[number];

// 백엔드 MediaFormat enum
export type MediaFormat = "VINYL" | "CD" | "CASSETTE" | "OTHER";
export const MEDIA_FORMAT_LABEL: Record<MediaFormat, string> = { VINYL: "LP", CD: "CD", CASSETTE: "카세트", OTHER: "그 외" };

export type GroupBuySuggestion = {
    productId: number;
    mediaFormat: MediaFormat;  // 가격 계산에 쓴 형식 (형식 정보가 없으면 OTHER)
    mediaQuantity: number;     // 장수
    limited: boolean;          // 한정판·컬러 (+10%)
    boxSet: boolean;           // 박스세트 (기본가 x 2.5)
    tier: number;              // 고른 구간 (= 목표 인원)
    itemPrice: number;         // 추천 가격 (100원 단위 반올림)
    totalShippingFee: number;  // 고른 구간의 공동 배송 총액 (안내용)
    soloShippingFee: number;   // 개별 배송비
    shippingFeeTier1: number;  // 10명 미만 1인 배송비
    shippingFeeTier2: number;  // 10~19명
    shippingFeeTier3: number;  // 20명 이상
    targetCount: number;       // 목표 인원
    maxCount: number;          // 한정 수량 (목표 x 3)
    maxPerMember: number;      // 1인당 최대 구매 수량
    startAt: string;           // 시작 일시 (지금), "2026-12-15T10:00:00"
    endAt: string;             // 종료 일시 (지금 + 14일)
};

export const GROUP_BUY_SUGGESTION_PATH = "/api/admin/group-buys/suggestion";

export async function fetchGroupBuySuggestion(
    productId: number,
    tier: GroupBuySuggestionTier,
    signal?: AbortSignal
): Promise<GroupBuySuggestion> {
    if (USE_MOCK) return mockGroupBuySuggestion(productId, tier);
    return apiGet<GroupBuySuggestion>(GROUP_BUY_SUGGESTION_PATH, { productId, tier }, signal, { auth: true }); // 관리자 전용 → 토큰 필요
}

export async function createGroupBuy(body: GroupBuyCreateRequest, signal?: AbortSignal): Promise<number> {
    if (USE_MOCK) return mockCreateGroupBuy(body);
    return apiPost<number>(GROUP_BUY_CREATE_PATH, body, signal);
}

// 공동구매 등록 화면 에러 문구: getErrorMessage(e, GROUP_BUY_CREATE_ERRORS)
export const GROUP_BUY_CREATE_ERRORS: Record<string, string> = {
    [ERROR_CODE.ACCESS_DENIED]: "관리자만 공동구매를 등록할 수 있어요.",
    [ERROR_CODE.PRODUCT_NOT_FOUND]: "상품을 찾을 수 없어요. 상품을 다시 선택해 주세요.",
};

// 공동구매 등록 화면의 상품 고르기 목록 (최신순 100개까지)
export async function fetchProductOptions(signal?: AbortSignal): Promise<ProductSummary[]> {
    if (USE_MOCK) return [...mockProducts].sort(mockSorts.LATEST);
    const data = await apiGet<Page<ProductSummary> | ProductSummary[]>("/api/products", { size: 100, sortBy: "LATEST" }, signal);
    return toPage(data).content;
}

// 상품 상세 이미지 업로드: 상품을 먼저 등록한 뒤 POST /api/admin/products/{productId}/images
// multipart의 files에 1~10장 (jpg·jpeg·png·webp, 장당 5MB) → 201, data = 이번에 추가된 이미지 [{imageId, imageUrl, sortOrder}]
// 기존 이미지 뒤에 순서대로 붙고, 썸네일이 없으면 첫 이미지가 썸네일이 됨 / 하나라도 잘못되면 아무것도 저장 안 됨
// 400 PRODUCT_002 형식 오류 · PRODUCT_003 크기 초과 · COMMON_001 파일 없음/10장 초과 / 403 AUTH_004 / 404 PRODUCT_001
// imageUrl은 "/uploads/..." 상대 주소 → 화면에서는 resolveImageUrl()로 감싸서 씀
export const productImagesPath = (productId: number) => `${PRODUCT_CREATE_PATH}/${productId}/images`;

// 백엔드 업로드 제한과 같은 값 (보내기 전에 화면에서 먼저 걸러냄)
export const PRODUCT_IMAGE_MAX_COUNT = 10;
export const PRODUCT_IMAGE_MAX_BYTES = 5 * 1024 * 1024;
const PRODUCT_IMAGE_TYPES = ["image/jpeg", "image/png", "image/webp"];

// 올릴 수 없는 사진이면 이유, 괜찮으면 null
export function checkProductImage(file: File): string | null {
    if (!PRODUCT_IMAGE_TYPES.includes(file.type)) return "jpg·png·webp 사진만 올릴 수 있어요.";
    if (file.size > PRODUCT_IMAGE_MAX_BYTES) return "사진은 장당 5MB까지 올릴 수 있어요.";
    return null;
}

export async function uploadProductImages(productId: number, files: File[], signal?: AbortSignal): Promise<ProductImage[]> {
    if (USE_MOCK) return files.map((f, i) => ({ imageId: i + 1, imageUrl: URL.createObjectURL(f), sortOrder: i }));
    const form = new FormData();
    files.forEach((f) => form.append("files", f));
    return apiPostForm<ProductImage[]>(productImagesPath(productId), form, signal);
}

// 상품 이미지 한 장 삭제: DELETE /api/admin/products/{productId}/images/{imageId} (관리자) → 200, data = 남은 이미지 목록 (sortOrder 순)
// DB 기록과 업로드 폴더의 실제 파일을 같이 지움 (파일 삭제가 실패해도 기록은 지워짐)
// 지운 이미지가 썸네일이면 남은 이미지 중 sortOrder가 가장 작은 것이 썸네일, 남은 게 없으면 썸네일 null
// 남은 이미지의 sortOrder는 바뀌지 않음
// 401 AUTH_005 / 403 AUTH_004 관리자만 / 404 PRODUCT_001 상품 없음 · PRODUCT_004 이미지 없음(없는 imageId이거나 다른 상품의 이미지)
export async function deleteProductImage(
    productId: number,
    imageId: number,
    current: ProductImage[],
    signal?: AbortSignal
): Promise<ProductImage[]> {
    if (USE_MOCK) return current.filter((img) => img.imageId !== imageId);
    return apiDelete<ProductImage[]>(`${productImagesPath(productId)}/${imageId}`, undefined, signal);
}

// 이미지를 지운 뒤의 썸네일 (백엔드와 같은 규칙): 지운 게 썸네일이었으면 남은 것 중 sortOrder가 가장 작은 것, 없으면 null
export function thumbnailAfterDelete(thumbnailUrl: string | null, deleted: ProductImage, remaining: ProductImage[]): string | null {
    if (thumbnailUrl !== deleted.imageUrl) return thumbnailUrl;
    const first = [...remaining].sort((a, b) => a.sortOrder - b.sortOrder)[0];
    return first?.imageUrl ?? null;
}

// 상품 사진 순서 변경: PUT /api/admin/products/{productId}/images/order (관리자), body { imageIds: [15, 12, 13] }
// 이 상품의 사진 imageId 전체를 원하는 순서대로 보냄 → 200, data = 새 순서의 사진 목록 (sortOrder가 1부터 다시 매겨짐)
// 썸네일이 비었거나 이 상품의 사진 중 하나였으면 새 첫 사진이 썸네일이 됨 (외부 주소 썸네일은 그대로) → thumbnailAfterReorder
// 400 COMMON_001 빈 목록·null 포함 · PRODUCT_005 같은 imageId 중복 / 403 AUTH_004 관리자만
// 404 PRODUCT_001 상품 없음 · PRODUCT_004 없는 사진(그 사이 삭제됨) / 409 PRODUCT_006 빠진 사진 있음(그 사이 추가됨)
export async function reorderProductImages(
    productId: number,
    imageIds: number[],
    current: ProductImage[],
    signal?: AbortSignal
): Promise<ProductImage[]> {
    if (USE_MOCK) {
        return imageIds
            .map((id) => current.find((img) => img.imageId === id))
            .filter((img): img is ProductImage => !!img)
            .map((img, i) => ({ ...img, sortOrder: i + 1 }));
    }
    return apiPut<ProductImage[]>(`${productImagesPath(productId)}/order`, { imageIds }, signal);
}

// 순서를 바꾼 뒤의 썸네일 (백엔드 Product.replaceThumbnailOnReorder와 같은 규칙)
// 썸네일이 null이거나 바꾸기 전 사진 중 하나였으면 새 첫 사진, 아니면(수정 API로 넣은 외부 주소) 그대로
export function thumbnailAfterReorder(thumbnailUrl: string | null, before: ProductImage[], after: ProductImage[]): string | null {
    if (thumbnailUrl !== null && !before.some((img) => img.imageUrl === thumbnailUrl)) return thumbnailUrl;
    return after[0]?.imageUrl ?? thumbnailUrl;
}


// ---------------- 상품 수정 (관리자) ----------------
// ※ 경로는 Swagger를 보고 맞춰야 함 (등록 경로 뒤에 /{productId}를 붙인 PATCH로 가정)
export const productUpdatedPath = (productId: number) => `${PRODUCT_CREATE_PATH}/${productId}`;

// 바꿀 값만 보냄: 빠지거나 null인 값은 바뀌지 않음
// description·thumbnailUrl은 ""를 보내면 값이 지워짐
// discontinued: true = 단종 처리, false = 판매 재개 / 평점·리뷰 수는 바꿀 수 없음
export type ProductUpdateRequest = {
    categoryId?: number | null;
    name?: string | null;
    description?: string | null;
    thumbnailUrl?: string | null;
    itemCondition?: ItemCondition | null;
    discontinued?: boolean | null;
};

// PATCH 상품 수정 → 200, data = 수정된 상품 상세
// 400 COMMON_001 입력값 오류(message "필드: 이유") / 403 AUTH_004 관리자만
// 404 PRODUCT_001 없는 상품 / 404 CATEGORY_001 없는 카테고리
export async function updateProduct(productId: number, body: ProductUpdateRequest, signal?: AbortSignal): Promise<ProductDetail> {
    if (USE_MOCK) return mockUpdateProduct(productId, body);
    return apiPatch<ProductDetail>(productUpdatedPath(productId), body, signal);
}

// 상품 수정 화면 에러 문구: getErrorMessage(e, PRODUCT_UPDATE_ERRORS)
// COMMON_001은 여기 없으므로 백엔드 message("필드: 이유")에서 이유만 보여줌
export const PRODUCT_UPDATE_ERRORS: Record<string, string> = {
    [ERROR_CODE.ACCESS_DENIED]: "관리자만 상품을 수정할 수 있어요.",
    [ERROR_CODE.PRODUCT_NOT_FOUND]: "존재하지 않는 상품이에요. 이미 삭제됐을 수 있어요.",
    [ERROR_CODE.CATEGORY_NOT_FOUND]: "존재하지 않는 카테고리예요. 카테고리를 다시 선택해 주세요.",
    [ERROR_CODE.PRODUCT_IMAGE_NOT_FOUND]: "이미 삭제됐거나 이 상품의 사진이 아니에요. 화면을 새로 고쳐 주세요.",
    [ERROR_CODE.PRODUCT_IMAGE_ORDER_DUPLICATED]: "같은 사진이 두 번 들어 있어요.",
    [ERROR_CODE.PRODUCT_IMAGE_ORDER_MISMATCH]: "다른 관리자가 사진을 바꿨어요. 화면을 새로 고쳐 주세요.",
};

// ---------------- 상품 상세 ----------------
export type ProductImage = {
    imageId: number;
    imageUrl: string;
    sortOrder: number;
};

// 평점 분포: 5점부터 1점까지 항상 5칸
export type RatingBucket = {
    rating: number;  // 5~1
    count: number;   // 리뷰 수
    percent: number; // 비율 0~100 (평점 바 너비로 그대로 사용)
};

// 백엔드 ProductDetailResponse 기준 (수정일 필드 이름은 updatedAt)
export type ProductDetail = {
    productId: number;
    categoryId: number;
    categoryName: string;
    name: string;
    description: string | null;
    thumbnailUrl: string | null;
    images: ProductImage[];      // sortOrder 순
    itemCondition: ItemCondition;
    discontinued: boolean;
    avgRating: number;
    reviewCount: number;
    createdAt: string;
    updatedAt: string;
    groupBuy: GroupBuy | null;            // 카드와 같은 형식 (대표 공동구매 1건), 없으면 null
    ratingDistribution: RatingBucket[];   // 5점 → 1점
    // 외부 상품(Discogs)에서 가져온 상품이면 "discogs"와 출처 링크, 직접 등록한 상품은 null
    // 값이 있으면 상품 정보 옆에 "Data provided by Discogs." 출처 링크(externalUrl)를 보여 줌
    externalSource?: string | null;
    externalUrl?: string | null;
};

// 배송비 비교 문구: "개별 ₩38,000 → 공동 ₩9,500, 75% 절감"
export function shippingCompareText(g: Pick<GroupBuy, "soloShippingFee" | "perPersonShippingFee" | "savingRate">) {
    return `개별 ₩${g.soloShippingFee.toLocaleString()} → 공동 ₩${g.perPersonShippingFee.toLocaleString()}, ${Math.round(g.savingRate)}% 절감`;
}

// 남은 일수 → "D-5" / "D-Day" / "마감" (OPEN이어도 마감 시각이 지났으면 "마감")
export function ddayText(g: Pick<GroupBuy, "dDay" | "endAt">) {
    if (isPastEnd(g.endAt) || g.dDay < 0) return "마감";
    return g.dDay === 0 ? "D-Day" : `D-${g.dDay}`;
}

// GET /api/products/{productId} (로그인 불필요) → 200이면 정상, 그 외는 에러로 처리
export async function fetchProductDetail(productId: number, signal?: AbortSignal): Promise<ProductDetail> {
    if (USE_MOCK) return mockFetchProductDetail(productId);
    return apiGet<ProductDetail>(`/api/products/${productId}`, {}, signal);
}

// 상세 화면 뱃지용: "신상" / "중고 · 단종"
export function conditionText(p: { itemCondition: ItemCondition; discontinued: boolean }) {
    return [conditionLabel[p.itemCondition] ?? p.itemCondition, p.discontinued ? "단종" : ""].filter(Boolean).join(" · ");
}

// 모집 상태 문구 (OPEN이어도 마감 시각이 지났으면 "마감")
export function recruitText(g: { status: GroupBuyStatus; endAt: string }) {
    return g.status === "OPEN" && isPastEnd(g.endAt) ? "마감" : (recruitLabel[g.status] ?? g.status);
}

// ---------------- 카드 표시용 변환 ----------------
const conditionLabel: Record<string, string> = { NEW: "신상", USED: "중고" };
const recruitLabel: Record<string, string> = { OPEN: "모집 중", SUCCESS: "모집 성공", FAILED: "모집 실패" };

// 백엔드 응답 → 카드(Image) props. 응답 필드 이름이 다르면 여기만 고치면 됨
export function toCardProps(p: ProductSummary) {
    const status = [conditionLabel[p.itemCondition] ?? p.itemCondition, p.discontinued ? "단종" : ""]
        .filter(Boolean)
        .join(" · ");
    const base = {
        image: resolveImageUrl(p.thumbnailUrl), name: p.name, category: p.categoryName, status,
        // 평점·리뷰 수: 공동구매 여부와 상관없이 표시 (평점순 정렬 결과를 카드에서 확인할 수 있게)
        rating: Number(p.avgRating) || 0, reviewCount: p.reviewCount ?? 0,
    };
    const g = p.groupBuy;
    // 공동구매가 없으면(null) 공동구매 정보 영역은 숨김
    if (!g) return { ...base, hasGroupBuy: false };
    return {
        ...base,
        // 상태가 OPEN이어도 마감 시각이 지났으면 "마감"으로 표시 (마감 처리 전 최대 1분 차이)
        recruit: g.status === "OPEN" && isPastEnd(g.endAt) ? "마감" : (recruitLabel[g.status] ?? g.status),
        price: g.itemPrice,
        shippingText: shippingCompareText(g),
        joined: g.participantCount,
        goal: g.targetCount,
        rate: g.achievementRate,
        remaining: g.remainingQuantity,
        dDay: g.dDay,
        dDayText: ddayText(g),
        country: g.originCountry ?? undefined, // 카드(Image)의 원산지 prop 이름은 country
        remoteUnavailable: g.remoteAreaShippable === false, // 제주·도서산간 배송 불가 안내
    };
}

// ---------------- 예시 데이터 (백엔드 연결 전) ----------------
const mockCategories: Category[] = [
    { categoryId: 1, name: "캐릭터 굿즈" },
    { categoryId: 2, name: "피규어" },
    { categoryId: 3, name: "봉제인형" },
];

// thumbnailUrl은 사진 추가 전까지 null
const mockProducts: ProductSummary[] = [
    {
        productId: 1, name: "단종 굿즈 세트", categoryId: 1, categoryName: "캐릭터 굿즈", itemCondition: "NEW", discontinued: true,
        thumbnailUrl: null, avgRating: 4.7, reviewCount: 12, createdAt: "2026-12-01T10:00:00",
        groupBuy: { groupBuyId: 1, status: "OPEN", itemPrice: 89000, perPersonShippingFee: 9500, soloShippingFee: 38000, savedShippingFee: 28500, savingRate: 75, participantCount: 18, targetCount: 30, endAt: "2026-12-13T23:59:59", achievementRate: 60, remainingQuantity: 12, maxPerMember: 2, dDay: 5, originCountry: "일본",
            shippingFeeTiers: [{ minParticipants: 1, maxParticipants: 9, shippingFee: 12000 }, { minParticipants: 10, maxParticipants: 19, shippingFee: 9500 }, { minParticipants: 20, maxParticipants: null, shippingFee: 7000 }], nextTierParticipantsNeeded: 2, nextTierShippingFee: 7000, finalShippingFee: null },
    },
    {
        productId: 2, name: "행사 한정 피규어", categoryId: 2, categoryName: "피규어", itemCondition: "NEW", discontinued: false,
        thumbnailUrl: null, avgRating: 4.3, reviewCount: 5, createdAt: "2026-12-02T10:00:00",
        groupBuy: { groupBuyId: 2, status: "OPEN", itemPrice: 125000, perPersonShippingFee: 11000, soloShippingFee: 42000, savedShippingFee: 31000, savingRate: 74, participantCount: 9, targetCount: 30, endAt: "2026-12-20T23:59:59", achievementRate: 30, remainingQuantity: 21, maxPerMember: 3, dDay: 12, originCountry: "미국", remoteAreaShippable: false,
            shippingFeeTiers: [{ minParticipants: 1, maxParticipants: 9, shippingFee: 14000 }, { minParticipants: 10, maxParticipants: 19, shippingFee: 11000 }, { minParticipants: 20, maxParticipants: null, shippingFee: 8000 }], nextTierParticipantsNeeded: 1, nextTierShippingFee: 11000, finalShippingFee: null },
    },
    {
        productId: 3, name: "한정판 봉제 인형", categoryId: 3, categoryName: "봉제인형", itemCondition: "NEW", discontinued: false,
        thumbnailUrl: null, avgRating: 4.9, reviewCount: 20, createdAt: "2026-12-03T10:00:00",
        groupBuy: { groupBuyId: 3, status: "SUCCESS", itemPrice: 45000, perPersonShippingFee: 6000, soloShippingFee: 25000, savedShippingFee: 19000, savingRate: 76, participantCount: 30, targetCount: 30, endAt: "2026-12-05T23:59:59", achievementRate: 100, remainingQuantity: 0, maxPerMember: 1, dDay: -3, originCountry: "일본", shippingStatus: "DELIVERED", deliveredAt: "2026-12-08T14:30:00",
            shippingFeeTiers: [{ minParticipants: 1, maxParticipants: 9, shippingFee: 9000 }, { minParticipants: 10, maxParticipants: 19, shippingFee: 7500 }, { minParticipants: 20, maxParticipants: null, shippingFee: 6000 }], nextTierParticipantsNeeded: null, nextTierShippingFee: null, finalShippingFee: 6000 },
    },
    {
        productId: 4, name: "중고 한정 피규어", categoryId: 2, categoryName: "피규어", itemCondition: "USED", discontinued: true,
        thumbnailUrl: null, avgRating: 4.1, reviewCount: 3, createdAt: "2026-12-04T10:00:00",
        groupBuy: null,
    },
];

const rate = (p: ProductSummary) => p.groupBuy?.achievementRate ?? -1;
const remainingQty = (p: ProductSummary) => p.groupBuy?.remainingQuantity ?? Number.MAX_SAFE_INTEGER;
const mockSorts: Record<SortBy, (a: ProductSummary, b: ProductSummary) => number> = {
    LATEST: (a, b) => b.createdAt.localeCompare(a.createdAt),
    ACHIEVEMENT_RATE: (a, b) => rate(b) - rate(a),
    DEADLINE: (a, b) => (a.groupBuy?.endAt ?? "9999").localeCompare(b.groupBuy?.endAt ?? "9999"),
    REMAINING: (a, b) => remainingQty(a) - remainingQty(b),
    RATING: (a, b) => b.avgRating - a.avgRating,
};

async function mockFetchProducts(q: ProductQuery): Promise<Page<ProductSummary>> {
    await new Promise((r) => setTimeout(r, 300));
    // 없는 categoryId → 백엔드와 같은 404 + CATEGORY_001
    if (q.categoryId && !mockCategories.some((c) => String(c.categoryId) === q.categoryId)) {
        throw new ApiError(404, ERROR_CODE.CATEGORY_NOT_FOUND, "카테고리를 찾을 수 없습니다.");
    }
    const keyword = (q.keyword ?? "").toLowerCase();
    const list = mockProducts
        .filter((p) =>
            (!keyword || p.name.toLowerCase().includes(keyword)) &&
            (!q.categoryId || String(p.categoryId) === q.categoryId) &&
            (!q.itemCondition || p.itemCondition === q.itemCondition) &&
            (q.discontinued === undefined || p.discontinued === q.discontinued) &&
            (!q.groupBuyStatus || p.groupBuy?.status === q.groupBuyStatus) &&
            (!q.originCountry || p.groupBuy?.originCountry === q.originCountry) &&
            (q.shippingRegion !== "REMOTE" || (!!p.groupBuy && p.groupBuy.remoteAreaShippable !== false))
        )
        .sort(mockSorts[q.sortBy ?? "LATEST"]);

    const page = q.page ?? 0;
    return {
        content: list.slice(page * PAGE_SIZE, (page + 1) * PAGE_SIZE),
        totalElements: list.length,
        totalPages: Math.ceil(list.length / PAGE_SIZE),
        page,
        size: PAGE_SIZE,
        hasNext: (page + 1) * PAGE_SIZE < list.length,
    };
}

async function mockFetchProductDetail(productId: number): Promise<ProductDetail> {
    await new Promise((r) => setTimeout(r, 200));
    const p = mockProducts.find((m) => m.productId === productId);
    if (!p) throw new ApiError(404, ERROR_CODE.PRODUCT_NOT_FOUND, "상품을 찾을 수 없습니다.");
    return {
        productId: p.productId,
        categoryId: p.categoryId,
        categoryName: p.categoryName,
        name: p.name,
        description: mockDescriptions.get(p.productId) || null,
        thumbnailUrl: p.thumbnailUrl || "/product.jpg",
        // 관리자 상품 수정 화면에서 상세 사진 삭제를 눌러 볼 수 있게 예시 사진 2장 (public/ 폴더)
        images: [
            { imageId: 1, imageUrl: "/product.jpg", sortOrder: 1 },
            { imageId: 2, imageUrl: "/product.png", sortOrder: 2 },
        ],
        itemCondition: p.itemCondition,
        discontinued: p.discontinued,
        avgRating: p.avgRating,
        reviewCount: p.reviewCount,
        createdAt: p.createdAt,
        updatedAt: p.createdAt,
        groupBuy: p.groupBuy,
        // 5점 → 1점, 항상 5칸
        ratingDistribution: [
            { rating: 5, count: 8, percent: 67 },
            { rating: 4, count: 3, percent: 25 },
            { rating: 3, count: 1, percent: 8 },
            { rating: 2, count: 0, percent: 0 },
            { rating: 1, count: 0, percent: 0 },
        ],
    };
}

// 공동구매 상세 예시: 상품 예시 데이터의 공동구매로 만듦 (상세에만 있는 값은 고정값)
async function mockFetchGroupBuyDetail(groupBuyId: number): Promise<GroupBuyDetail> {
    await new Promise((r) => setTimeout(r, 200));
    // 지난 회차 예시 (FAILED → 배송 없음)
    const past = mockPastRounds.find((r) => r.groupBuyId === groupBuyId);
    if (past) {
        return {
            ...past,
            totalShippingFee: past.perPersonShippingFee * past.targetCount,
            maxCount: past.participantCount + past.remainingQuantity,
            currentCount: past.participantCount,
            shippingStatus: "NONE",
            deliveredAt: null,
            createdAt: past.startAt,
        };
    }
    const p = mockProducts.find((m) => m.groupBuy?.groupBuyId === groupBuyId);
    const g = p?.groupBuy;
    if (!p || !g) throw new ApiError(404, ERROR_CODE.GROUP_BUY_NOT_FOUND, "공동구매를 찾을 수 없습니다.");
    const startAt = "2026-12-01T00:00:00";
    return {
        groupBuyId: g.groupBuyId,
        productId: p.productId,
        productName: p.name,
        thumbnailUrl: p.thumbnailUrl,
        originCountry: g.originCountry,
        itemPrice: g.itemPrice,
        totalShippingFee: g.perPersonShippingFee * g.targetCount,
        soloShippingFee: g.soloShippingFee,
        perPersonShippingFee: g.perPersonShippingFee,
        savedShippingFee: g.savedShippingFee,
        savingRate: g.savingRate,
        targetCount: g.targetCount,
        participantCount: g.participantCount,
        achievementRate: g.achievementRate,
        maxCount: g.participantCount + g.remainingQuantity,
        currentCount: g.participantCount,
        remainingQuantity: g.remainingQuantity,
        maxPerMember: g.maxPerMember,
        shippingFeeTiers: g.shippingFeeTiers,
        nextTierParticipantsNeeded: g.nextTierParticipantsNeeded ?? null,
        nextTierShippingFee: g.nextTierShippingFee ?? null,
        finalShippingFee: g.finalShippingFee ?? null,
        startAt,
        endAt: g.endAt,
        status: g.status,
        shippingStatus: g.shippingStatus ?? "NONE",
        deliveredAt: g.deliveredAt ?? null,
        createdAt: startAt,
        remoteAreaShippable: g.remoteAreaShippable !== false,
    };
}

// 지난 회차 예시 (상품 목록에는 최근 회차만 보이므로 여기에만 둠)
const mockPastRounds: GroupBuyRound[] = [
    {
        groupBuyId: 101, productId: 3, productName: "한정판 봉제 인형", thumbnailUrl: null, originCountry: "일본",
        itemPrice: 45000, soloShippingFee: 25000, perPersonShippingFee: 6000, savedShippingFee: 19000, savingRate: 76,
        targetCount: 30, participantCount: 12, achievementRate: 40, remainingQuantity: 18,
        startAt: "2026-11-01T00:00:00", endAt: "2026-11-10T23:59:59", status: "FAILED",
    },
];

async function mockFetchGroupBuyRounds(productId: number): Promise<Page<GroupBuyRound>> {
    await new Promise((r) => setTimeout(r, 200));
    const current: GroupBuyRound[] = mockProducts
        .filter((p) => p.productId === productId && p.groupBuy)
        .map((p) => {
            const g = p.groupBuy!;
            return {
                groupBuyId: g.groupBuyId, productId: p.productId, productName: p.name, thumbnailUrl: p.thumbnailUrl,
                originCountry: g.originCountry, itemPrice: g.itemPrice, soloShippingFee: g.soloShippingFee,
                perPersonShippingFee: g.perPersonShippingFee, savedShippingFee: g.savedShippingFee, savingRate: g.savingRate,
                targetCount: g.targetCount, participantCount: g.participantCount, achievementRate: g.achievementRate,
                remainingQuantity: g.remainingQuantity, startAt: "2026-12-01T00:00:00", endAt: g.endAt, status: g.status,
            };
        });
    const list = [...current, ...mockPastRounds.filter((r) => r.productId === productId)];
    return toPage(list);
}

// 예시 데이터 수정: 보낸 값(null·undefined 아님)만 반영
const mockDescriptions = new Map<number, string>();

// mock 모드에서 등록한 상품은 브라우저(localStorage)에 저장 → 주소창 이동·새로고침 뒤에도 목록에 남음
// 예시 상품(1~4번)은 저장하지 않음 / 지우려면 콘솔에서 localStorage.removeItem("mockCreatedProducts")
const MOCK_SAVED_KEY = "mockCreatedProducts";
const MOCK_SEED_MAX_ID = Math.max(...mockProducts.map((p) => p.productId));
type SavedMockProduct = ProductSummary & { description?: string };
try {
    const saved = JSON.parse(localStorage.getItem(MOCK_SAVED_KEY) ?? "[]") as SavedMockProduct[];
    for (const { description, ...p } of saved) {
        mockProducts.push(p);
        if (description) mockDescriptions.set(p.productId, description);
    }
} catch {
    // 저장값이 깨졌으면 무시 (예시 데이터만 씀)
}
function saveMockProducts() {
    const created: SavedMockProduct[] = mockProducts
        .filter((p) => p.productId > MOCK_SEED_MAX_ID)
        // 고른 사진(blob: 주소)은 새로고침하면 못 쓰므로 저장하지 않음 → 사진 없음으로 보임
        .map((p) => ({
            ...p,
            thumbnailUrl: p.thumbnailUrl?.startsWith("blob:") ? null : p.thumbnailUrl,
            description: mockDescriptions.get(p.productId),
        }));
    try {
        localStorage.setItem(MOCK_SAVED_KEY, JSON.stringify(created));
    } catch {
        // 저장 공간이 없으면 이번 화면에서만 보임
    }
}

// 추천값 예시: 예시 상품에는 형식 정보가 없어서 백엔드처럼 그 외(OTHER) 1장으로 계산
// (백엔드 GroupBuyPricingPolicy 표의 OTHER 줄: 기본가 30,000 · 개별 배송비 20,000 · 총액 10명 100,000 / 20명 150,000 / 30명 180,000)
async function mockGroupBuySuggestion(productId: number, tier: GroupBuySuggestionTier): Promise<GroupBuySuggestion> {
    await new Promise((r) => setTimeout(r, 200));
    if (!mockProducts.some((m) => m.productId === productId)) {
        throw new ApiError(404, ERROR_CODE.PRODUCT_NOT_FOUND, "상품을 찾을 수 없습니다.");
    }
    const totals: Record<GroupBuySuggestionTier, number> = { 10: 100_000, 20: 150_000, 30: 180_000 };
    const toLocal = (d: Date) => {
        const local = new Date(d.getTime() - d.getTimezoneOffset() * 60_000);
        return local.toISOString().slice(0, 19);
    };
    const now = new Date();
    return {
        productId, mediaFormat: "OTHER", mediaQuantity: 1, limited: false, boxSet: false, tier,
        itemPrice: 30_000, totalShippingFee: totals[tier], soloShippingFee: 20_000,
        shippingFeeTier1: totals[10] / 10, shippingFeeTier2: totals[10] / 10, shippingFeeTier3: totals[20] / 20,
        targetCount: tier, maxCount: tier * 3, maxPerMember: 3,
        startAt: toLocal(now), endAt: toLocal(new Date(now.getTime() + 14 * 86_400_000)),
    };
}

// 예시 데이터 공동구매 등록: 백엔드와 같은 순서로 확인하고 그 상품의 최근 공동구매로 넣음
async function mockCreateGroupBuy(body: GroupBuyCreateRequest): Promise<number> {
    await new Promise((r) => setTimeout(r, 300));
    const p = mockProducts.find((m) => m.productId === body.productId);
    if (!p) throw new ApiError(404, ERROR_CODE.PRODUCT_NOT_FOUND, "상품을 찾을 수 없습니다.");
    if (!(new Date(body.endAt) > new Date(body.startAt)) || !(new Date(body.endAt) > new Date())) {
        throw new ApiError(400, ERROR_CODE.GROUP_BUY_002, "공동구매 기간이 올바르지 않습니다.");
    }
    if (body.maxCount < body.targetCount) throw new ApiError(400, ERROR_CODE.GROUP_BUY_TARGET_OVER_LIMIT, "목표 인원은 한정 수량보다 클 수 없습니다.");
    const allowed = maxAllowedPerMember(body.maxCount, body.targetCount);
    if (body.maxPerMember < 1 || body.maxPerMember > allowed) {
        throw new ApiError(400, ERROR_CODE.GROUP_BUY_INVALID_MAX_PER_MEMBER, `1인당 구매 수량은 1 이상, 한정 수량 ÷ 목표 인원(내림) 이하로 정해야 합니다. (최대 ${allowed}개)`);
    }
    if (!(body.shippingFeeTier1 >= body.shippingFeeTier2 && body.shippingFeeTier2 >= body.shippingFeeTier3)) {
        throw new ApiError(400, ERROR_CODE.GROUP_BUY_INVALID_SHIPPING_FEE_TIERS, "구간 배송비는 인원이 많은 구간일수록 같거나 낮아야 합니다.");
    }
    if (p.groupBuy?.status === "OPEN") throw new ApiError(409, ERROR_CODE.GROUP_BUY_ALREADY_OPEN, "이미 모집 중인 공동구매가 있습니다.");

    const groupBuyId = Math.max(0, ...mockProducts.map((m) => m.groupBuy?.groupBuyId ?? 0), ...mockPastRounds.map((r) => r.groupBuyId)) + 1;
    const perPerson = body.shippingFeeTier1; // 0명 → 첫 참여자는 10명 미만 구간
    const saved = Math.max(0, body.soloShippingFee - perPerson);
    p.groupBuy = {
        groupBuyId, status: "OPEN", itemPrice: body.itemPrice, perPersonShippingFee: perPerson,
        soloShippingFee: body.soloShippingFee, savedShippingFee: saved,
        savingRate: body.soloShippingFee > 0 ? Math.floor((saved * 100) / body.soloShippingFee) : 0,
        participantCount: 0, targetCount: body.targetCount, endAt: body.endAt, achievementRate: 0,
        remainingQuantity: body.maxCount, maxPerMember: body.maxPerMember,
        dDay: Math.ceil((new Date(body.endAt).getTime() - Date.now()) / 86400000), originCountry: body.originCountry,
        remoteAreaShippable: body.remoteAreaShippable ?? true,
        shippingFeeTiers: [
            { minParticipants: 1, maxParticipants: 9, shippingFee: body.shippingFeeTier1 },
            { minParticipants: 10, maxParticipants: 19, shippingFee: body.shippingFeeTier2 },
            { minParticipants: 20, maxParticipants: null, shippingFee: body.shippingFeeTier3 },
        ],
        // 다음 구간 안내: 배송비가 실제로 내려가는 구간 (백엔드 GroupBuy.getNextTierParticipantsNeeded와 같은 규칙)
        ...(body.shippingFeeTier2 < body.shippingFeeTier1
            ? { nextTierParticipantsNeeded: 10, nextTierShippingFee: body.shippingFeeTier2 }
            : body.shippingFeeTier3 < body.shippingFeeTier1
              ? { nextTierParticipantsNeeded: 20, nextTierShippingFee: body.shippingFeeTier3 }
              : { nextTierParticipantsNeeded: null, nextTierShippingFee: null }),
        finalShippingFee: null,
    };
    saveMockProducts();
    return groupBuyId;
}

async function mockUpdateProduct(productId: number, body: ProductUpdateRequest): Promise<ProductDetail> {
    const p = mockProducts.find((m) => m.productId === productId);
    if (!p) throw new ApiError(404, ERROR_CODE.PRODUCT_NOT_FOUND, "상품을 찾을 수 없습니다.");
    if (body.categoryId != null) {
        const c = mockCategories.find((m) => m.categoryId === body.categoryId);
        if (!c) throw new ApiError(404, ERROR_CODE.CATEGORY_NOT_FOUND, "카테고리를 찾을 수 없습니다.");
        p.categoryId = c.categoryId;
        p.categoryName = c.name;
    }
    if (body.name != null) {
        if (!body.name.trim()) throw new ApiError(400, ERROR_CODE.INVALID_INPUT, "name: 상품명을 입력해 주세요.");
        p.name = body.name;
    }
    if (body.itemCondition != null) p.itemCondition = body.itemCondition;
    if (body.discontinued != null) p.discontinued = body.discontinued;
    if (body.thumbnailUrl != null) p.thumbnailUrl = body.thumbnailUrl || null; // "" → 지움
    if (body.description != null) mockDescriptions.set(productId, body.description);
    saveMockProducts();

    return mockFetchProductDetail(productId);
}
