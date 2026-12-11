import { useEffect, useState } from "react";
import { X } from "lucide-react";
import { useNavigate, useSearchParams } from "react-router-dom";
import { FILTER_PARAMS } from "./filterOptions";
import { FilterGroupList } from "./FilterGroups";
import { useFilterGroups, type FilterDraft } from "./useFilterGroups";

// 모바일 필터 패널: 아래에서 올라오는 패널(바텀 시트) (PC는 헤더 "전체" 아래로 펼쳐지는 패널 Category)
// 상품 목록 오른쪽의 [필터] 버튼으로 엶 / 그룹은 위아래로 쌓아 세로로 맞춤
// 항목은 PC와 같음 (카테고리·상태·모집·원산지·배송지(준비 중))
// 열 때 지금 주소의 필터로 시작 → "필터 적용"을 눌러야 /products?param=value 로 반영 (검색어·정렬은 유지)
// 어두운 바깥·X·Esc를 누르면 적용하지 않고 닫힘
type Props = { open: boolean; onClose: () => void };

export default function MobileFilterDrawer({ open, onClose }: Props) {
    const navigate = useNavigate();
    const [searchParams] = useSearchParams();
    const groups = useFilterGroups();
    const [draft, setDraft] = useState<FilterDraft>({});

    // 열릴 때마다 지금 주소의 필터 값으로 시작
    const [wasOpen, setWasOpen] = useState(open);
    if (open !== wasOpen) {
        setWasOpen(open);
        if (open) setDraft(Object.fromEntries(FILTER_PARAMS.map((p) => [p, searchParams.get(p)])));
    }

    // Esc로 닫기 + 열려 있는 동안 뒤 화면 스크롤 막기
    useEffect(() => {
        if (!open) return;
        const onKeyDown = (e: KeyboardEvent) => {
            if (e.key === "Escape") onClose();
        };
        document.addEventListener("keydown", onKeyDown);
        const prevOverflow = document.body.style.overflow;
        document.body.style.overflow = "hidden";
        return () => {
            document.removeEventListener("keydown", onKeyDown);
            document.body.style.overflow = prevOverflow;
        };
    }, [open, onClose]);

    const toggleOption = (param: string, value: string) =>
        setDraft((prev) => ({ ...prev, [param]: prev[param] === value ? null : value }));

    const apply = () => {
        const next = new URLSearchParams(searchParams);
        for (const param of FILTER_PARAMS) {
            const value = draft[param];
            if (value) next.set(param, value);
            else next.delete(param);
        }
        next.delete("page"); // 조건이 바뀌면 1페이지부터
        onClose();
        const qs = next.toString();
        navigate(qs ? `/products?${qs}` : "/products");
    };

    return (
        <div className={`m-filter ${open ? "open" : ""}`} aria-hidden={!open}>
            <div className="m-filter-backdrop" onClick={onClose} />
            <aside className="m-filter-drawer" role="dialog" aria-modal="true" aria-label="필터">
                <span className="m-filter-handle" aria-hidden="true" />
                <div className="m-filter-head">
                    <p className="m-filter-title">필터</p>
                    <button type="button" aria-label="필터 닫기" className="m-filter-close" onClick={onClose}>
                        <X size={20} />
                    </button>
                </div>
                <div className="m-filter-body">
                    <FilterGroupList groups={groups} draft={draft} onToggle={toggleOption} />
                </div>
                <div className="m-filter-actions">
                    <button type="button" className="filter-reset" onClick={() => setDraft({})}>
                        초기화
                    </button>
                    <button type="button" className="filter-apply" onClick={apply}>
                        필터 적용
                    </button>
                </div>
            </aside>
        </div>
    );
}
