import { useState } from "react";
import { Search } from "lucide-react";
import HeaderIcon from "./HeaderIcon";
import Category from "./Category";
import "../pages/Home.css";

// MyPage와 같은 공통 헤더 (로고 + 검색창 + 아이콘 메뉴 + 카테고리)
export default function PageHeader() {
  const [keyword, setKeyword] = useState("");

  return (
    <>
      <header className="App-header">
        <div className="header-left">
          <p className="logo">로고</p>
          <div className="search-box">
            <Search size={10} className="search-icon" />
            <input
              className="search-input"
              type="text"
              value={keyword}
              onChange={(e) => setKeyword(e.target.value)}
              placeholder="품번, 키워드로 검색"
            />
          </div>
        </div>

        <nav className="header-right">
          <HeaderIcon />
        </nav>
      </header>
      <div>
        <Category />
      </div>
    </>
  );
}
