import { apiGet, ApiError, ERROR_CODE, USE_MOCK } from "./client";

// ---------------- 타입 ----------------
// ※ 응답 필드 이름은 Swagger(GET /api/products, GET /api/categories)를 보고 맞춰야 함
export type ItemCondition = "NEW" | "USED";
export type SortBy = "LATEST" | "ACHIEVEMENT_RATE" | "DEADLINE" | "RATING";

export type Category = {
    id: number;
    name: string;
};


export type GroupBuyStatus = "OPEN" | "SUCCESS" | "FAILED";

export type GroupBuy = {
    groupBuyId: number;
    status: GroupBuyStatus;
    itemPrice: number;            // 공동구매가
    perPersonShippingFee: number; // 1인당 배송비
    participantCount: number;     // 현재 참여 인원
    targetCount: number;          // 목표 인원
    endAt: string;                // 마감 일시
    achievementRate: number;      // 달성률 (0~100 퍼센트로 가정)
    remainingQuantity: number;    // 남은 수량
    dDay: number;                 // 마감까지 남은 일수 (0 = 오늘 마감, 음수 = 지남)
};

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
    keyword?: string;
    categoryId?: string;
    itemCondition?: ItemCondition;   // 신상 NEW / 중고 USED
    discontinued?: boolean;          // 단종 true / 판매 중 false
    groupBuyStatus?: "OPEN";         // 모집 중만
    sortBy?: SortBy;
    page?: number;                   // 0부터
};

export const PAGE_SIZE = 12; // 백엔드 기본값

// ---------------- API ----------------
// GET /api/products → 없는 categoryId면 404 CATEGORY_001
export async function fetchProducts(query: ProductQuery, signal?: AbortSignal): Promise<Page<ProductSummary>> {
    if (USE_MOCK) return mockFetchProducts(query);
    const data = await apiGet<Page<ProductSummary> | ProductSummary[]>("/api/products", query, signal);
    // 배열로만 내려오는 경우도 처리
    return Array.isArray(data)
        ? { content: data, totalElements: data.length, totalPages: 1, page: 0, size: data.length, hasNext: false }
        : data;
}

// GET /api/categories
export async function fetchCategories(signal?: AbortSignal): Promise<Category[]> {
    if (USE_MOCK) return mockCategories;
    return apiGet<Category[]>("/api/categories", {}, signal);
}

// ---------------- 카드 표시용 변환 ----------------
const conditionLabel: Record<string, string> = { NEW: "신상", USED: "중고" };
const recruitLabel: Record<string, string> = { OPEN: "모집 중", SUCCESS: "모집 성공", FAILED: "모집 실패" };

// 백엔드 응답 → 카드(Image) props. 응답 필드 이름이 다르면 여기만 고치면 됨
export function toCardProps(p: ProductSummary) {
    const status = [conditionLabel[p.itemCondition] ?? p.itemCondition, p.discontinued ? "단종" : ""]
        .filter(Boolean)
        .join(" · ");
    const base = { image: p.thumbnailUrl ?? "", name: p.name, category: p.categoryName, status };
    const g = p.groupBuy;
    // 공동구매가 없으면 가격·배송비 정보도 없음 → 안내 문구만 표시
    if (!g) return { ...base, hasGroupBuy: false };
    return {
        ...base,
        recruit: recruitLabel[g.status] ?? g.status,
        price: g.itemPrice,
        shippingFee: g.perPersonShippingFee,
        joined: g.participantCount,
        goal: g.targetCount,
        rate: g.achievementRate,
        remaining: g.remainingQuantity,
        dDay: g.dDay,
    };
}

// ---------------- 예시 데이터 (백엔드 연결 전) ----------------
const mockCategories: Category[] = [
    { id: 1, name: "캐릭터 굿즈" },
    { id: 2, name: "피규어" },
    { id: 3, name: "봉제인형" },
];

// thumbnailUrl은 사진 추가 전까지 null
const mockProducts: ProductSummary[] = [
    {
        productId: 1, name: "단종 굿즈 세트", categoryId: 1, categoryName: "캐릭터 굿즈", itemCondition: "NEW", discontinued: true,
        thumbnailUrl: null, avgRating: 4.7, reviewCount: 12, createdAt: "2026-12-01T10:00:00",
        groupBuy: { groupBuyId: 1, status: "OPEN", itemPrice: 89000, perPersonShippingFee: 9500, participantCount: 18, targetCount: 30, endAt: "2026-12-13T23:59:59", achievementRate: 60, remainingQuantity: 12, dDay: 5 },
    },
    {
        productId: 2, name: "행사 한정 피규어", categoryId: 2, categoryName: "피규어", itemCondition: "NEW", discontinued: false,
        thumbnailUrl: null, avgRating: 4.3, reviewCount: 5, createdAt: "2026-12-02T10:00:00",
        groupBuy: { groupBuyId: 2, status: "OPEN", itemPrice: 125000, perPersonShippingFee: 11000, participantCount: 9, targetCount: 30, endAt: "2026-12-20T23:59:59", achievementRate: 30, remainingQuantity: 21, dDay: 12 },
    },
    {
        productId: 3, name: "한정판 봉제 인형", categoryId: 3, categoryName: "봉제인형", itemCondition: "NEW", discontinued: false,
        thumbnailUrl: null, avgRating: 4.9, reviewCount: 20, createdAt: "2026-12-03T10:00:00",
        groupBuy: { groupBuyId: 3, status: "SUCCESS", itemPrice: 45000, perPersonShippingFee: 6000, participantCount: 30, targetCount: 30, endAt: "2026-12-05T23:59:59", achievementRate: 100, remainingQuantity: 0, dDay: -3 },
    },
    {
        productId: 4, name: "중고 한정 피규어", categoryId: 2, categoryName: "피규어", itemCondition: "USED", discontinued: true,
        thumbnailUrl: null, avgRating: 4.1, reviewCount: 3, createdAt: "2026-12-04T10:00:00",
        groupBuy: null,
    },
];

const rate = (p: ProductSummary) => p.groupBuy?.achievementRate ?? -1;
const mockSorts: Record<SortBy, (a: (typeof mockProducts)[number], b: (typeof mockProducts)[number]) => number> = {
    LATEST: (a, b) => b.productId - a.productId,
    ACHIEVEMENT_RATE: (a, b) => rate(b) - rate(a),
    DEADLINE: (a, b) => (a.groupBuy?.endAt ?? "9999").localeCompare(b.groupBuy?.endAt ?? "9999"),
    RATING: (a, b) => b.avgRating - a.avgRating,
};

async function mockFetchProducts(q: ProductQuery): Promise<Page<ProductSummary>> {
    await new Promise((r) => setTimeout(r, 300));
    // 없는 categoryId → 백엔드와 같은 404 + CATEGORY_001
    if (q.categoryId && !mockCategories.some((c) => String(c.id) === q.categoryId)) {
        throw new ApiError(404, ERROR_CODE.CATEGORY_NOT_FOUND, "카테고리를 찾을 수 없습니다.");
    }
    const keyword = (q.keyword ?? "").toLowerCase();
    const list = mockProducts
        .filter((p) =>
            (!keyword || p.name.toLowerCase().includes(keyword)) &&
            (!q.categoryId || String(p.categoryId) === q.categoryId) &&
            (!q.itemCondition || p.itemCondition === q.itemCondition) &&
            (q.discontinued === undefined || p.discontinued === q.discontinued) &&
            (!q.groupBuyStatus || p.groupBuy?.status === q.groupBuyStatus)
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
