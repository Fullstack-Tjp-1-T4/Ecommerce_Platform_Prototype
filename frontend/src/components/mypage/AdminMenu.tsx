import { useEffect, useState } from "react";
import { Link } from "react-router-dom";
import { ChevronRight } from "lucide-react";
import { fetchGoneExternalProducts } from "../../api/external";

// 마이페이지 > 관리자 메뉴 (내 정보 role이 ADMIN일 때만 MyPage가 보여 줌)
//   관리자 화면으로 가는 입구: 상품 등록 · 외부 상품 가져오기 · 공동구매 등록 · 자동 가져온 상품 · 판매 중단 상품
//   판매 중단 상품: 모집 중인 공동구매가 남아 있는 상품 수를 "처리 필요 N" 배지로 표시
//     (GET /api/admin/external-products/gone, 외부 API는 부르지 않음. 못 불러오면 배지 없이 둠)

const items = [
    { key: "product", label: "상품 등록", to: "/admin/products" },
    { key: "external", label: "외부 상품 가져오기", to: "/admin/external-products" },
    { key: "groupBuy", label: "공동구매 등록", to: "/admin/group-buys" },
    { key: "auto", label: "자동 가져온 상품", to: "/admin/external-products?tab=auto" },
    { key: "gone", label: "판매 중단 상품", to: "/admin/external-products?tab=gone" },
] as const;

const GONE_CHECK_SIZE = 100; // 최근 100개까지 확인 (판매 중단 상품은 많지 않음)

export default function AdminMenu({ mobile = false }: { mobile?: boolean }) {
    const [needAction, setNeedAction] = useState(0);

    useEffect(() => {
        const controller = new AbortController();
        fetchGoneExternalProducts(0, GONE_CHECK_SIZE, controller.signal)
            .then((page) => setNeedAction(page.content.filter((p) => p.openGroupBuyCount > 0).length))
            .catch(() => {
                // 배지만 못 보여 줌
            });
        return () => controller.abort();
    }, []);

    const badge = (key: string) =>
        key === "gone" && needAction > 0 ? (
            <span className="ml-auto mr-1 px-1.5 py-0.5 rounded-full bg-[#fef3f2] text-[#b42318] text-[11px] font-bold">
                처리 필요 {needAction}
            </span>
        ) : null;

    if (mobile) {
        return (
            <>
                <h2 className="m-mypage-title">관리자 메뉴</h2>
                <ul className="list-none p-0 border-t border-line">
                    {items.map((m) => (
                        <li key={m.key} className="border-b border-line">
                            <Link to={m.to} className="flex items-center gap-2 w-full py-3.5 px-0.5 text-sm text-ink">
                                {m.label}
                                {badge(m.key) ?? <span className="ml-auto" />}
                                <ChevronRight size={16} className="text-[#8a86a0]" />
                            </Link>
                        </li>
                    ))}
                </ul>
            </>
        );
    }

    return (
        <nav className="mypage-menu" aria-label="관리자 메뉴">
            <p className="px-2.5 pt-2 pb-1 text-[11px] font-bold text-primary">관리자 메뉴</p>
            {items.map((m) => (
                <Link key={m.key} to={m.to} className="mypage-menu-item flex items-center">
                    {m.label}
                    {badge(m.key)}
                </Link>
            ))}
        </nav>
    );
}
