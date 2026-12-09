import { useEffect, useState } from "react";
import { Link, useLocation, useNavigate, useSearchParams } from "react-router-dom";
import { X } from "lucide-react";
import PcHeader from "../components/PcHeader";
import Image from "../components/Image";
import { MobileHeader, MobileTabBar } from "../components/MobileLayout";
import useIsMobile from "../hooks/useIsMobile";
import "./ProductList.css";
import { ApiError, ERROR_CODE, getErrorMessage, isAbortError } from "../api/client";
import {
    fetchCategories,
    fetchProducts,
    type Category as CategoryItem,
    type ItemCondition,
    type Page,
    type ProductSummary,
    type SortBy,
    toCardProps,
} from "../api/products";

// 필터 항목: 누르면 주소에 param=value 를 넣고, 다시 누르면 뺌
type FilterItem = { name: string; color: string; param: string; value: string };

// 상태: 신상·중고는 itemCondition(둘 중 하나), 단종은 discontinued=true (같이 쓸 수 있음)
const statusFilters: FilterItem[] = [
    { name: "신상", color: "purple", param: "itemCondition", value: "NEW" },
    { name: "중고", color: "pink", param: "itemCondition", value: "USED" },
    { name: "단종", color: "yellow", param: "discontinued", value: "true" },
];
// 배송지: 아직 백엔드 검색 조건이 없어서 "준비 중"으로 보여주고 누를 수 없게 함 (값은 그대로 둠)
const shippingFilters: FilterItem[] = [
    { name: "국내 일반", color: "green", param: "shippingRegion", value: "DOMESTIC" },
    { name: "제주·도서산간", color: "purple", param: "shippingRegion", value: "REMOTE" },
];
const recruitFilters: FilterItem[] = [
    { name: "모집 중만 보기", color: "green", param: "groupBuyStatus", value: "OPEN" },
];
// 원산지: country=일본 처럼 그대로 보냄
const countryFilters: FilterItem[] = [
    { name: "일본", color: "pink", param: "country", value: "일본" },
];
const categoryColors = ["pink", "yellow", "green", "purple"];

// 모바일 상태 칩: 하나만 선택
const mobileStatusChips: { label: string; itemCondition: string | null; discontinued: string | null }[] = [
    { label: "전체", itemCondition: null, discontinued: null },
    { label: "신상", itemCondition: "NEW", discontinued: null },
    { label: "중고", itemCondition: "USED", discontinued: null },
    { label: "단종", itemCondition: null, discontinued: "true" },
];

const sortOptions: { value: SortBy; label: string }[] = [
    { value: "LATEST", label: "최신순" },
    { value: "ACHIEVEMENT_RATE", label: "모집률순" },
    { value: "DEADLINE", label: "마감 임박순" },
    { value: "REMAINING_QUANTITY", label: "남은 수량순" },
    { value: "RATING", label: "평점순" },
];
const DEFAULT_SORT: SortBy = "LATEST"; // 백엔드 기본값과 같음

export default function ProductList() {
    const isMobile = useIsMobile();
    const navigate = useNavigate();
    const location = useLocation();
    // 검색·필터·정렬·페이지는 모두 주소에 저장 → 링크 공유/새로고침해도 유지
    // 예: /products?keyword=피규어&categoryId=2&itemCondition=USED&discontinued=true&sortBy=LATEST&page=2
    const [searchParams, setSearchParams] = useSearchParams();
    const keyword = searchParams.get("keyword") ?? "";
    const sortBy = (searchParams.get("sortBy") as SortBy | null) ?? DEFAULT_SORT;
    const page = Math.max(Number(searchParams.get("page")) || 1, 1); // 주소는 1부터, 백엔드는 0부터

    const [title, setTitle] = useState(keyword);
    // 주소의 검색어가 바뀌면(전체 목록 이동 등) 입력창도 맞춤
    const [prevKeyword, setPrevKeyword] = useState(keyword);
    if (keyword !== prevKeyword) {
        setPrevKeyword(keyword);
        setTitle(keyword);
    }

    // CATEGORY_001로 전체 목록에 왔을 때 보여줄 안내
    const notice = (location.state as { notice?: string } | null)?.notice;

    // 카테고리 목록 (GET /api/categories)
    const [categories, setCategories] = useState<CategoryItem[]>([]);
    useEffect(() => {
        const controller = new AbortController();
        fetchCategories(controller.signal)
            .then(setCategories)
            .catch(() => {}); // 실패하면 카테고리 필터만 안 보임
        return () => controller.abort();
    }, []);

    // 상품 목록 (GET /api/products)
    const [retry, setRetry] = useState(0);
    const queryString = searchParams.toString();
    const requestKey = `${queryString}|${retry}`;
    // 어떤 요청의 결과인지 key로 구분 → key가 다르면 아직 불러오는 중
    const [result, setResult] = useState<{ key: string; page: Page<ProductSummary> | null; error: unknown }>({
        key: "",
        page: null,
        error: null,
    });
    const loading = result.key !== requestKey;

    useEffect(() => {
        const params = new URLSearchParams(queryString);
        const controller = new AbortController();

        // ※ 값이 없거나 비어 있으면 undefined → 서버로 안 보냄 → 해당 조건은 "전체"
        //   (undefined/빈 값 파라미터를 빼는 처리는 api/client.ts apiGet에서 한 번 더 함)
        const get = (key: string) => params.get(key)?.trim() || undefined;
        const itemCondition = get("itemCondition");
        fetchProducts(
            {
                keyword: get("keyword"),
                categoryId: get("categoryId"),
                // 신상·중고: NEW/USED 일 때만 보냄, 그 외(빈 값 포함)는 전체
                itemCondition: itemCondition === "NEW" || itemCondition === "USED" ? (itemCondition as ItemCondition) : undefined,
                // 단종: "true"일 때만 discontinued=true, 그 외(빈 값 포함)는 전체
                discontinued: get("discontinued") === "true" ? true : undefined,
                groupBuyStatus: get("groupBuyStatus") === "OPEN" ? "OPEN" : undefined,
                // 원산지: 값이 있을 때만 country=일본 처럼 보냄, 비어 있으면 전체
                country: get("country"),
                sortBy: (params.get("sortBy") as SortBy | null) ?? DEFAULT_SORT,
                page: Math.max(Number(params.get("page")) || 1, 1) - 1,
            },
            controller.signal
        )
            .then((data) => setResult({ key: requestKey, page: data, error: null }))
            .catch((error: unknown) => {
                if (isAbortError(error)) return;
                // 404 + CATEGORY_001: 안내를 띄우고 전체 목록으로 보냄
                if (
                    error instanceof ApiError &&
                    error.status === 404 &&
                    error.code === ERROR_CODE.CATEGORY_NOT_FOUND
                ) {
                    navigate("/products", { replace: true, state: { notice: getErrorMessage(error) } });
                    return;
                }
                setResult({ key: requestKey, page: null, error });
            });
        return () => controller.abort();
    }, [queryString, requestKey, navigate]);

    // 주소 파라미터 변경 (조건이 바뀌면 1페이지로)
    const updateParams = (changes: Record<string, string | null>, resetPage = true) => {
        const next = new URLSearchParams(searchParams);
        for (const [key, value] of Object.entries(changes)) {
            if (value === null || value === "") next.delete(key);
            else next.set(key, value);
        }
        if (resetPage) next.delete("page");
        setSearchParams(next);
    };

    const handleSearch = () => updateParams({ keyword: title.trim() });

    const toggleFilter = ({ param, value }: FilterItem) =>
        updateParams({ [param]: searchParams.get(param) === value ? null : value });

    const closeNotice = () => navigate(location.pathname + location.search, { replace: true, state: null });

    const categoryFilters: FilterItem[] = categories.map((c, i) => ({
        name: c.name,
        color: categoryColors[i % categoryColors.length],
        param: "categoryId",
        value: String(c.categoryId),
    }));
    const filterGroups: { title: string; items: FilterItem[]; pending?: boolean }[] = [
        { title: "카테고리", items: categoryFilters },
        { title: "상태", items: statusFilters },
        { title: "배송지", items: shippingFilters, pending: true }, // 백엔드 검색 조건 생기면 pending 삭제
        { title: "모집", items: recruitFilters },
        { title: "원산지", items: countryFilters },
    ].filter((g) => g.items.length > 0);

    const products = result.page?.content ?? [];
    const totalPages = result.page?.totalPages ?? 0;

    // ---------- PC·모바일 공통 부분 ----------
    const searchForm = (
        <form
            onSubmit={(e) => {
                e.preventDefault();
                handleSearch();
            }}
        >
            <div className="product-search">
                <input type="text"
                className="product-search-input"
                value={title}
                onChange={(e) => setTitle(e.target.value)}
                placeholder={isMobile ? "검색어 입력" : "품번, 키워드로 검색"}
                />
                <button
                type="submit"
                className="product-search-btn">검색</button>
            </div>
        </form>
    );

    const noticeBox = notice && (
        // CATEGORY_001 → 전체 목록으로 이동한 뒤 보여주는 안내
        <div className="product-alert" role="alert">
            <span>{notice}</span>
            <button type="button" aria-label="안내 닫기" onClick={closeNotice}>
                <X size={14} />
            </button>
        </div>
    );

    const errorBox = (
        // 그 밖의 에러 (400 잘못된 필터 값, 서버 에러, 네트워크 끊김 등)
        <div className="product-notice">
            <p className="product-notice-title">상품 목록을 불러오지 못했어요</p>
            <p className="product-notice-desc">{getErrorMessage(result.error)}</p>
            <button type="button" className="product-notice-btn" onClick={() => setRetry((n) => n + 1)}>
                다시 시도
            </button>
        </div>
    );

    const toolbar = (
        <div className="product-toolbar">
            <p className="product-count">
                총 <span>{loading ? "-" : (result.page?.totalElements ?? 0)}개</span>
            </p>
            <select
                className="product-sort"
                value={sortBy}
                onChange={(e) => updateParams({ sortBy: e.target.value })}
            >
                {sortOptions.map(({ value, label }) => (
                    <option key={value} value={value}>정렬 · {label}</option>
                ))}
            </select>
        </div>
    );

    const productGrid = (
        <>
            <ul className="product-grid">
                {products.map((p) => (
                    <li key={p.productId} className="product-card">
                        <Link to={`/products/${p.productId}`} className="product-card-link">
                            {isMobile ? (
                                // 모바일 카드: 카테고리 뱃지·남은 수량 없이
                                <Image {...toCardProps(p)} category={undefined} showRemaining={false} />
                            ) : (
                                <Image {...toCardProps(p)} />
                            )}
                        </Link>
                    </li>
                ))}
            </ul>
            {/* 결과가 없으면 백엔드가 빈 목록을 줌 */}
            {products.length === 0 && <p className="product-empty">상품이 없습니다</p>}
        </>
    );

    const pagination = totalPages > 1 && (
        <nav className="product-pagination">
            <button
                type="button"
                aria-label="이전 페이지"
                disabled={page <= 1}
                onClick={() => updateParams({ page: String(page - 1) }, false)}
            >
                {isMobile ? "‹" : "이전"}
            </button>
            {Array.from({ length: totalPages }, (_, i) => i + 1).map((n) => (
                <button
                    key={n}
                    type="button"
                    className={n === page ? "active" : ""}
                    onClick={() => updateParams({ page: n === 1 ? null : String(n) }, false)}
                >
                    {n}
                </button>
            ))}
            <button
                type="button"
                aria-label="다음 페이지"
                disabled={page >= totalPages}
                onClick={() => updateParams({ page: String(page + 1) }, false)}
            >
                {isMobile ? "›" : "다음"}
            </button>
        </nav>
    );

    const listArea =
        result.error && !loading ? (
            errorBox
        ) : (
            <>
                {toolbar}
                {loading ? (
                    <p className="product-empty">상품을 불러오는 중이에요...</p>
                ) : (
                    <>
                        {productGrid}
                        {pagination}
                    </>
                )}
            </>
        );

    // ---------- 모바일 (M2) ----------
    if (isMobile) {
        return (
            <div className="m-page">
                <MobileHeader title="상품 목록" />
                <main className="m-list">
                    {searchForm}

                    <div className="m-chips">
                        {mobileStatusChips.map((c) => {
                            const active =
                                searchParams.get("itemCondition") === c.itemCondition &&
                                searchParams.get("discontinued") === c.discontinued;
                            return (
                                <button
                                    key={c.label}
                                    type="button"
                                    className={`m-chip ${active ? "active" : ""}`}
                                    onClick={() =>
                                        updateParams({ itemCondition: c.itemCondition, discontinued: c.discontinued })
                                    }
                                >
                                    {c.label}
                                </button>
                            );
                        })}
                    </div>

                    {noticeBox}
                    {listArea}
                </main>
                <MobileTabBar active="products" />
            </div>
        );
    }

    // ---------- PC ----------
    return (
        <>
            {/* 헤더 검색창과 본문 검색창은 같은 값을 씀 */}
            <PcHeader keyword={title} onKeywordChange={setTitle} onSearch={(k) => updateParams({ keyword: k })} />
            <div className="product-layout">
            <aside className="filter">
                <h2 className="filter-title">필터</h2>
                {filterGroups.map(({ title, items, pending }) => {
                    // 준비 중인 그룹: 항목은 보여주되 누를 수 없음 (백엔드 검색 조건이 생기면 pending만 지우면 됨)
                    if (pending) {
                        return (
                            <div key={title} className="filter-group">
                                <h3>
                                    {title} <span className="filter-pending">준비 중</span>
                                </h3>
                                {items.map((item) => (
                                    <p key={`${item.param}-${item.value}`} className="filter-item disabled" aria-disabled="true">
                                        <span className={`filter-box ${item.color}`} />
                                        {item.name}
                                    </p>
                                ))}
                            </div>
                        );
                    }
                    // "전체": 이 그룹이 쓰는 파라미터를 모두 지움 (예: 상태 → itemCondition, discontinued)
                    const groupParams = [...new Set(items.map((item) => item.param))];
                    const allActive = groupParams.every((param) => !searchParams.get(param));
                    return (
                    <div key={title} className="filter-group">
                        <h3>{title}</h3>
                        <p
                            className={`filter-item ${allActive ? "active" : ""}`}
                            onClick={() => updateParams(Object.fromEntries(groupParams.map((param) => [param, null])))}
                        >
                            <span className="filter-box gray" />
                            전체
                        </p>
                        {items.map((item) => {
                            const active = searchParams.get(item.param) === item.value;
                            return (
                                <p
                                    key={`${item.param}-${item.value}`}
                                    className={`filter-item ${active ? "active" : ""}`}
                                    onClick={() => toggleFilter(item)}
                                >
                                    <span className={`filter-box ${item.color}`} />
                                    {item.name}
                                </p>
                            );
                        })}
                    </div>
                    );
                })}
            </aside>
            <div className="product-main">
                {searchForm}
                {noticeBox}
                {listArea}
            </div>
            </div>
        </>
    );
}
