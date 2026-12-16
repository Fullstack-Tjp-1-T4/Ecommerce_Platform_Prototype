import { useEffect, useRef, useState } from "react";
import { ChevronDown, Menu } from "lucide-react";
import { useLocation, useNavigate, useSearchParams } from "react-router-dom";
import { FILTER_PARAMS } from "./filterOptions";
import { FilterGroupList } from "./FilterGroups";
import { useFilterGroups, type FilterDraft } from "./useFilterGroups";

// PC 카테고리 바 + "전체"를 누르면 열리는 필터 패널 (모바일은 아래에서 올라오는 MobileFilterDrawer)
// 패널은 화면을 밀어내지 않고 카테고리 바 바로 아래(왼쪽 정렬, 최대 1080px)에 그림자와 함께 겹쳐서 뜸
// 바깥을 누르거나 Esc를 누르면 닫힘
// 패널에서 고른 값은 "필터 적용"을 눌러야 /products?param=value 로 반영됨
//   상품 목록에서 열면 지금 주소의 필터를 그대로 불러오고, 검색어·정렬은 유지함
export default function Category() {
    const [open, setOpen] = useState(false);
    const [draft, setDraft] = useState<FilterDraft>({});
    const navigate = useNavigate();
    const location = useLocation();
    const [searchParams] = useSearchParams();
    const rootRef = useRef<HTMLDivElement>(null);
    const onProducts = location.pathname === "/products";

    // 필터 항목(카테고리·상태·모집·원산지): 모바일 필터 패널과 같이 씀 (FilterGroups.tsx)
    const groups = useFilterGroups();
    // 바의 카테고리 이름 = 필터의 카테고리 그룹
    const categories = groups.find((g) => g.title === "카테고리")?.options ?? [];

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
    const goCategory = (categoryId: string) => {
        setOpen(false);
        navigate(`/products?categoryId=${categoryId}`);
    };

    return (
        <div ref={rootRef} className="category-bar relative border-b border-line bg-white">
            <div className="category-bar-inner site-container flex flex-row items-center gap-8 h-[60px] text-[15px] text-ink">
                <button
                    type="button"
                    aria-expanded={open}
                    onClick={togglePanel}
                    className="category-all flex items-center gap-2 h-10 px-5 rounded-full bg-primary text-white font-bold cursor-pointer hover:bg-primary-dark"
                >
                    <Menu size={18} />
                    전체
                    <ChevronDown size={14} className={`transition-transform ${open ? "rotate-180" : ""}`} />
                </button>
                {categories.map((c) => (
                    <button
                        key={c.value}
                        type="button"
                        onClick={() => goCategory(c.value)}
                        className={`category-item py-2 cursor-pointer hover:text-primary ${
                            selectedId === c.value ? "active text-primary font-bold" : ""
                        }`}
                    >
                        {c.label}
                    </button>
                ))}
            </div>

            {open && (
                <div className="absolute left-0 right-0 top-full z-50 site-container pt-2">
                    <div className="filter-panel">
                        <FilterGroupList groups={groups} draft={draft} onToggle={toggleOption} />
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
