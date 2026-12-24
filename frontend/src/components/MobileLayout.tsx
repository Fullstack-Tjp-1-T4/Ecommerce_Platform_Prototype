import type { ReactNode } from "react";
import { Link, useNavigate } from "react-router-dom";
import { ChevronLeft, Heart, House, LayoutGrid, Search, ShoppingCart, User } from "lucide-react";

// ---------------- 모바일 상단 헤더 ----------------
// logo: 왼쪽에 "로고" / title: 왼쪽에 화면 이름 / onBack: 뒤로가기 버튼
// icons=false 면 오른쪽 검색·장바구니 아이콘 숨김
type MobileHeaderProps = {
    logo?: boolean;
    title?: string;
    onBack?: () => void;
    icons?: boolean;
};

export function MobileHeader({ logo, title, onBack, icons = true }: MobileHeaderProps) {
    const navigate = useNavigate();
    return (
        <header className="sticky top-0 z-40 flex items-center h-14 px-4 bg-white border-b border-[#DCE6F0]">
            {onBack && (
                <button type="button" aria-label="뒤로가기" className="-ml-1 mr-2 p-1 cursor-pointer" onClick={onBack}>
                    <ChevronLeft size={22} />
                </button>
            )}
            {logo && (
                <Link to="/" className="font-bold text-[#141413]">
                    해외직구
                </Link>
            )}
            {title && <h1 className={`font-bold text-base ${onBack ? "" : "ml-2"}`}>{title}</h1>}

            {icons && (
                <div className="ml-auto flex items-center gap-4">
                    <button type="button" aria-label="검색" className="cursor-pointer" onClick={() => navigate("/products")}>
                        <Search size={21} />
                    </button>
                    {/* 장바구니 → /cart-new (새 장바구니 화면. /cart 주소는 그대로 둠) */}
                    <Link to="/cart-new" aria-label="장바구니">
                        <ShoppingCart size={22} />
                    </Link>
                </div>
            )}
        </header>
    );
}

// ---------------- 모바일 하단 탭바 ----------------
type Tab = "home" | "products" | "liked" | "my";

const tabs: { key: Tab; label: string; to: string; icon: ReactNode }[] = [
    { key: "home", label: "홈", to: "/", icon: <House size={21} /> },
    { key: "products", label: "상품", to: "/products", icon: <LayoutGrid size={21} /> },
    { key: "liked", label: "찜", to: "#", icon: <Heart size={21} /> }, // 찜 페이지 생기면 주소 연결
    { key: "my", label: "마이", to: "/mypage", icon: <User size={21} /> },
];

export function MobileTabBar({ active }: { active: Tab }) {
    return (
        <nav className="fixed bottom-0 inset-x-0 z-40 flex h-14 bg-white border-t border-[#DCE6F0]">
            {tabs.map((t) => (
                <Link
                    key={t.key}
                    to={t.to}
                    className={`flex-1 flex flex-col items-center justify-center gap-0.5 text-[11px] ${
                        active === t.key ? "text-[#141413]" : "text-[#6b6880]"
                    }`}
                >
                    {t.icon}
                    {t.label}
                </Link>
            ))}
        </nav>
    );
}
