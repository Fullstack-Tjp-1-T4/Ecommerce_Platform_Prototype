import { useEffect, useRef, useState } from "react";
import { ChevronDown } from "lucide-react";
import { useLocation, useNavigate, useSearchParams } from "react-router-dom";
import { fetchCategories, type Category as CategoryItem } from "../api/products";

// 드롭다운의 상태·배송지 메뉴: 누르면 /products?param=value 로 이동
// pending: 백엔드 검색 조건이 아직 없어 "준비 중"으로 보여주고 누를 수 없음
const fixedMenus: { title: string; pending?: boolean; items: { label: string; param: string; value: string }[] }[] = [
    {
        title: "상태",
        items: [
            { label: "신상", param: "itemCondition", value: "NEW" },
            { label: "중고", param: "itemCondition", value: "USED" },
            { label: "단종", param: "discontinued", value: "true" },
        ],
    },
    {
        title: "배송지",
        pending: true,
        items: [
            { label: "국내 일반", param: "shippingRegion", value: "DOMESTIC" },
            { label: "제주·도서산간", param: "shippingRegion", value: "REMOTE" },
        ],
    },
];

const menuBtn = "px-10 py-0.5 cursor-pointer hover:text-blue-600";

export default function Category() {
    const [open, setOpen] = useState(false);
    const navigate = useNavigate();
    const location = useLocation();
    const [searchParams] = useSearchParams();
    const rootRef = useRef<HTMLDivElement>(null);

    // 카테고리 목록은 백엔드(GET /api/categories)에서 받아옴 → 백엔드에 추가된 카테고리도 자동으로 보임
    const [categories, setCategories] = useState<CategoryItem[]>([]);
    useEffect(() => {
        const controller = new AbortController();
        fetchCategories(controller.signal)
            .then(setCategories)
            .catch(() => {}); // 실패하면 "전체"만 보임
        return () => controller.abort();
    }, []);

    // 드롭다운이 열려 있을 때 바깥을 누르거나 Esc를 누르면 닫음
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

    // 선택 표시는 주소 기준 (목록 페이지에서 categoryId가 같으면 파란 글씨)
    const onProducts = location.pathname === "/products";
    const selectedId = onProducts ? searchParams.get("categoryId") : null;

    const go = (param?: string, value?: string) => {
        setOpen(false);
        navigate(param && value ? `/products?${new URLSearchParams({ [param]: value })}` : "/products");
    };

    return (
        <div className="relative" ref={rootRef}>
            <div className="flex flex-row items-center justify-start gap-4 px-10 py-2 text-sm text-ink border-b border-line">
                <button
                    type="button"
                    aria-expanded={open}
                    onClick={() => setOpen((v) => !v)}
                    className={`flex items-center gap-1 py-2 cursor-pointer ${open ? "text-blue-600" : "text-gray-700"}`}
                >
                    전체
                    <ChevronDown size={12} className={open ? "rotate-180" : ""} />
                </button>
                {categories.map((c) => (
                    <button
                        key={c.categoryId}
                        type="button"
                        onClick={() => go("categoryId", String(c.categoryId))}
                        className={`py-2 cursor-pointer ${selectedId === String(c.categoryId) ? "text-blue-600" : "text-gray-700"}`}
                    >
                        {c.name}
                    </button>
                ))}
            </div>

            {open && (
                <div className="absolute top-full left-0 z-50 bg-white flex flex-row items-start justify-start ml-5 gap-2 px-3 py-5 text-xs text-ink w-fit rounded-xl border border-line shadow-primary/20 shadow-md">
                    <div className="flex flex-col gap-3 items-center">
                        <p className="font-bold">카테고리</p>
                        <button type="button" onClick={() => go()} className={menuBtn}>
                            전체 상품
                        </button>
                        {categories.map((c) => (
                            <button key={c.categoryId} type="button" onClick={() => go("categoryId", String(c.categoryId))} className={menuBtn}>
                                {c.name}
                            </button>
                        ))}
                    </div>
                    {fixedMenus.map(({ title, pending, items }) => (
                        <div key={title} className="flex flex-col gap-3 items-center">
                            <p className="font-bold">
                                {title}
                                {pending && <span className="ml-1 font-normal text-[11px] text-muted">준비 중</span>}
                            </p>
                            {items.map((item) =>
                                pending ? (
                                    <span key={item.label} aria-disabled="true" className="px-10 py-0.5 text-[#b5b1c6]">
                                        {item.label}
                                    </span>
                                ) : (
                                    <button key={item.label} type="button" onClick={() => go(item.param, item.value)} className={menuBtn}>
                                        {item.label}
                                    </button>
                                )
                            )}
                        </div>
                    ))}
                </div>
            )}
        </div>
    );
}
