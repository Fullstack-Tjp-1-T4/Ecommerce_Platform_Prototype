import { useEffect, useRef, useState } from "react";
import { ChevronDown, Menu } from "lucide-react";
import { useLocation, useNavigate, useSearchParams } from "react-router-dom";
import { fetchCategories, fetchOriginCountries, type Category as CategoryItem } from "../api/products";
import { FILTER_PARAMS, fixedFilterGroups, type FilterGroup } from "./filterOptions";

// PC 카테고리 바 + "전체"를 누르면 열리는 필터 패널
// 패널은 화면을 밀어내지 않고 카테고리 바 바로 아래(왼쪽 정렬, 최대 1080px)에 그림자와 함께 겹쳐서 뜸
// 바깥을 누르거나 Esc를 누르면 닫힘
// 패널에서 고른 값은 "필터 적용"을 눌러야 /products?param=value 로 반영됨
//   상품 목록에서 열면 지금 주소의 필터를 그대로 불러오고, 검색어·정렬은 유지함
type Draft = Record<string, string | null>;

export default function Category() {
    const [open, setOpen] = useState(false);
    const [draft, setDraft] = useState<Draft>({});
    const navigate = useNavigate();
    const location = useLocation();
    const [searchParams] = useSearchParams();
    const rootRef = useRef<HTMLDivElement>(null);
    const onProducts = location.pathname === "/products";

    // 카테고리 목록은 백엔드(GET /api/categories)에서 받아옴 → 백엔드에 추가된 카테고리도 자동으로 보임
    const [categories, setCategories] = useState<CategoryItem[]>([]);
    useEffect(() => {
        const controller = new AbortController();
        fetchCategories(controller.signal)
            .then(setCategories)
            .catch(() => {}); // 실패하면 카테고리 항목만 안 보임
        return () => controller.abort();
    }, []);

    // 원산지 목록은 백엔드 공동구매에 실제로 있는 값 (예: 독일·미국·일본·프랑스)
    const [countries, setCountries] = useState<string[]>([]);
    useEffect(() => {
        const controller = new AbortController();
        fetchOriginCountries(controller.signal)
            .then(setCountries)
            .catch(() => {}); // 실패하면 원산지 항목만 안 보임
        return () => controller.abort();
    }, []);

    // 패널이 열려 있을 때 바깥을 누르거나 Esc를 누르면 닫음
    useEffect(() => {
        if (!open) return;
        const onPointerDown = (e: PointerEvent) => {
            if (!rootRef.current?.contains(e.target as Node)) setOpen(false);
        };
        const onKeyDown = (e: KeyboardEvent) => {
            if (e.key === "Escape") setOpen(false);
        };
        document.addEventListener("pointerdown", onPointerDown);
        document.addEventListener("keydown", onKeyDown);
        return () => {
            document.removeEventListener("pointerdown", onPointerDown);
            document.removeEventListener("keydown", onKeyDown);
        };
    }, [open]);

    const groups: FilterGroup[] = [
        {
            title: "카테고리",
            options: categories.map((c) => ({ label: c.name, param: "categoryId", value: String(c.categoryId) })),
        },
        ...fixedFilterGroups.filter((g) => !g.pending),
        {
            // country=일본 처럼 그대로 보냄
            title: "원산지",
            options: countries.map((c) => ({ label: c, param: "country", value: c })),
        },
        ...fixedFilterGroups.filter((g) => g.pending), // 준비 중인 그룹은 맨 뒤
    ].filter((g) => g.options.length > 0);

    // 열 때 상품 목록이면 지금 주소의 필터 값으로 시작
    const togglePanel = () => {
        if (!open) {
            setDraft(
                onProducts ? Object.fromEntries(FILTER_PARAMS.map((p) => [p, searchParams.get(p)])) : {}
            );
        }
        setOpen((v) => !v);
    };

    const toggleOption = (param: string, value: string) =>
        setDraft((prev) => ({ ...prev, [param]: prev[param] === value ? null : value }));

    const apply = () => {
        const next = new URLSearchParams(onProducts ? searchParams : undefined);
        for (const param of FILTER_PARAMS) {
            const value = draft[param];
            if (value) next.set(param, value);
            else next.delete(param);
        }
        next.delete("page"); // 조건이 바뀌면 1페이지부터
        setOpen(false);
        const qs = next.toString();
        navigate(qs ? `/products?${qs}` : "/products");
    };

    // 바의 카테고리 이름: 누르면 그 카테고리만 보기
    const selectedId = onProducts ? searchParams.get("categoryId") : null;
    const goCategory = (categoryId: number) => {
        setOpen(false);
        navigate(`/products?categoryId=${categoryId}`);
    };

    return (
        <div ref={rootRef} className="relative border-b border-line bg-white">
            <div className="site-container flex flex-row items-center gap-8 h-[60px] text-[15px] text-ink">
                <button
                    type="button"
                    aria-expanded={open}
                    onClick={togglePanel}
                    className="flex items-center gap-2 h-10 px-5 rounded-full bg-primary text-white font-bold cursor-pointer hover:bg-primary-dark"
                >
                    <Menu size={18} />
                    전체
                    <ChevronDown size={14} className={`transition-transform ${open ? "rotate-180" : ""}`} />
                </button>
                {categories.map((c) => (
                    <button
                        key={c.categoryId}
                        type="button"
                        onClick={() => goCategory(c.categoryId)}
                        className={`py-2 cursor-pointer hover:text-primary ${
                            selectedId === String(c.categoryId) ? "text-primary font-bold" : ""
                        }`}
                    >
                        {c.name}
                    </button>
                ))}
            </div>

            {open && (
                <div className="absolute left-0 right-0 top-full z-50 site-container pt-2">
                    <div className="filter-panel">
                        <div className="filter-panel-groups">
                            {groups.map(({ title, options, pending }) => (
                                <div key={title} className="filter-panel-group">
                                    <p className="filter-panel-title">
                                        {title}
                                        {pending && <span className="filter-panel-pending">준비 중</span>}
                                    </p>
                                    <div className="filter-panel-options">
                                        {options.map((o) => {
                                            const active = draft[o.param] === o.value;
                                            return (
                                                <button
                                                    key={`${o.param}-${o.value}`}
                                                    type="button"
                                                    disabled={pending}
                                                    aria-pressed={active}
                                                    onClick={() => toggleOption(o.param, o.value)}
                                                    className={`filter-chip ${active ? "active" : ""}`}
                                                >
                                                    {o.label}
                                                </button>
                                            );
                                        })}
                                    </div>
                                </div>
                            ))}
                        </div>
                        <div className="filter-panel-actions">
                            <button type="button" className="filter-reset" onClick={() => setDraft({})}>
                                초기화
                            </button>
                            <button type="button" className="filter-apply" onClick={apply}>
                                필터 적용
                            </button>
                        </div>
                    </div>
                </div>
            )}
        </div>
    );
}
