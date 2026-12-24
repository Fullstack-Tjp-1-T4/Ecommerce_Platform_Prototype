import { useState } from "react";
import { Link, useNavigate } from "react-router-dom";
import { Search } from "lucide-react";
import "../pages/Home.css";
import HeaderIcon from "./HeaderIcon";
import Category from "./Category";

// PC 상단 헤더 (로고 + 검색창 + 로그인·마이페이지·장바구니) + 카테고리 바
// 모든 PC 화면이 같은 헤더를 씀 (PageHeader도 이 컴포넌트를 그대로 그림)
// 내용은 가운데 고정 폭(.site-container) 안에 모아서, 넓은 화면에서도 한눈에 보이게 함
// 검색: Enter를 누르면 /products?keyword=검색어 로 이동 (빈 값이면 전체 목록)
// 상품 목록처럼 검색어를 화면과 같이 써야 하면 keyword / onKeywordChange / onSearch를 넘김
type PcHeaderProps = {
    keyword?: string;
    onKeywordChange?: (value: string) => void;
    onSearch?: (value: string) => void;
    showCategory?: boolean; // 카테고리 바 (기본 표시, 관리자 화면은 숨김)
};

export default function PcHeader({ keyword, onKeywordChange, onSearch, showCategory = true }: PcHeaderProps) {
    const navigate = useNavigate();
    const [ownKeyword, setOwnKeyword] = useState("");
    const value = keyword ?? ownKeyword;
    const setValue = onKeywordChange ?? setOwnKeyword;

    const search = () => {
        const k = value.trim();
        if (onSearch) onSearch(k);
        else navigate(k ? `/products?keyword=${encodeURIComponent(k)}` : "/products");
    };

    return (
        <>
            <header className="App-header">
                <div className="site-container header-inner">
                    <Link to="/" className="logo">
                        해외직구
                    </Link>
                    <form
                        className="search-box"
                        role="search"
                        onSubmit={(e) => {
                            e.preventDefault();
                            search();
                        }}
                    >
                        <Search size={18} className="search-icon" />
                        <input
                            className="search-input"
                            type="text"
                            value={value}
                            onChange={(e) => setValue(e.target.value)}
                            placeholder="원하는 한정판 검색"
                            aria-label="상품 검색"
                        />
                    </form>

                    <nav className="header-right">
                        <HeaderIcon />
                    </nav>
                </div>
            </header>
            {showCategory && <Category />}
        </>
    );
}
