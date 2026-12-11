import { useEffect, useState } from "react";
import { fetchCategories, fetchOriginCountries } from "../api/products";
import { fixedFilterGroups, type FilterGroup } from "./filterOptions";

// 필터 항목 (PC 헤더 "전체" 패널 Category · 모바일 왼쪽 필터 패널 MobileFilterDrawer가 같이 씀)
export type FilterDraft = Record<string, string | null>;

// 카테고리(GET /api/categories) → 상태·모집 → 원산지(공동구매에 있는 국가) → 준비 중 그룹 순서
export function useFilterGroups(): FilterGroup[] {
    const [categories, setCategories] = useState<{ categoryId: number; name: string }[]>([]);
    useEffect(() => {
        const controller = new AbortController();
        fetchCategories(controller.signal)
            .then(setCategories)
            .catch(() => {}); // 실패하면 카테고리 항목만 안 보임
        return () => controller.abort();
    }, []);

    const [countries, setCountries] = useState<string[]>([]);
    useEffect(() => {
        const controller = new AbortController();
        fetchOriginCountries(controller.signal)
            .then(setCountries)
            .catch(() => {}); // 실패하면 원산지 항목만 안 보임
        return () => controller.abort();
    }, []);

    return [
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
}
