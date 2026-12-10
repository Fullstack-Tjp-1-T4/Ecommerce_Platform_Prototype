// 상품 목록 필터 항목 (헤더 "전체" 필터 패널 · 상품 목록 선택 칩에서 같이 씀)
// 누르면 주소에 param=value 를 넣고, 다시 누르면 뺌 (같은 param 안에서는 하나만 선택)
export type FilterOption = { label: string; param: string; value: string };

export type FilterGroup = {
    title: string;
    options: FilterOption[];
    pending?: boolean; // 백엔드 검색 조건이 아직 없어 "준비 중"으로 보여주고 누를 수 없음
};

// 카테고리는 백엔드(GET /api/categories)에서 받아와 맨 앞에 붙임
export const fixedFilterGroups: FilterGroup[] = [
    {
        // 신상·중고는 itemCondition(둘 중 하나), 단종은 discontinued=true (같이 쓸 수 있음)
        title: "상태",
        options: [
            { label: "신상", param: "itemCondition", value: "NEW" },
            { label: "중고", param: "itemCondition", value: "USED" },
            { label: "단종", param: "discontinued", value: "true" },
        ],
    },
    {
        title: "모집",
        options: [{ label: "모집중", param: "groupBuyStatus", value: "OPEN" }],
    },
    {
        // country=일본 처럼 그대로 보냄
        title: "원산지",
        options: [{ label: "일본", param: "country", value: "일본" }],
    },
    {
        title: "배송지",
        pending: true, // 백엔드 검색 조건이 생기면 삭제
        options: [
            { label: "국내 일반", param: "shippingRegion", value: "DOMESTIC" },
            { label: "제주·도서산간", param: "shippingRegion", value: "REMOTE" },
        ],
    },
];

// 필터로 쓰는 주소 파라미터 전부 (초기화할 때 지울 대상)
export const FILTER_PARAMS = ["categoryId", "itemCondition", "discontinued", "groupBuyStatus", "country", "shippingRegion"];
