import { useEffect, useState } from "react";
import { Link, useNavigate } from "react-router-dom";
import "./Home.css";
import HeaderIcon from "../components/HeaderIcon";
import { Search } from "lucide-react";
import Category from "../components/Category";
import Step from "../components/Step";
import Image from "../components/Image";
import { MobileHeader, MobileTabBar } from "../components/MobileLayout";
import useIsMobile from "../hooks/useIsMobile";
import { fetchCategories, fetchProducts, toCardProps, type Category as CategoryItem, type ProductSummary } from "../api/products";
import { getErrorMessage } from "../api/client";

// ---------------- 모바일 메인 (M1) ----------------
const mobileSteps = [
  { no: 1, label: "모집" },
  { no: 2, label: "합배송" },
  { no: 3, label: "절감액 계산" },
  { no: 4, label: "리뷰" },
];

function MobileHome() {
  const navigate = useNavigate();
  const [keyword, setKeyword] = useState("");
  const [categories, setCategories] = useState<CategoryItem[]>([]);
  // null = 불러오는 중
  const [products, setProducts] = useState<ProductSummary[] | null>(null);
  const [error, setError] = useState<unknown>(null);

  useEffect(() => {
    const controller = new AbortController();
    fetchCategories(controller.signal).then(setCategories).catch(() => {});
    // 모집 중인 공동구매: 모집률 높은 순 4개
    fetchProducts({ groupBuyStatus: "OPEN", sortBy: "ACHIEVEMENT_RATE" }, controller.signal)
      .then((page) => setProducts(page.content.slice(0, 4)))
      .catch((e: unknown) => {
        if (!controller.signal.aborted) setError(e);
      });
    return () => controller.abort();
  }, []);

  return (
    <div className="m-page">
      <MobileHeader logo />
      <main className="m-home">
        <form
          onSubmit={(e) => {
            e.preventDefault();
            const k = keyword.trim();
            navigate(k ? `/products?keyword=${encodeURIComponent(k)}` : "/products");
          }}
        >
          <input
            className="m-home-search"
            type="search"
            value={keyword}
            onChange={(e) => setKeyword(e.target.value)}
            placeholder="원하는 한정판 검색"
          />
        </form>

        <div className="m-home-banner">
          <p className="m-home-banner-label">참여자들이 아낀 배송비</p>
          <p className="m-home-banner-value">₩1,480,000</p>
          <p className="m-home-banner-desc">해외 직구 · 합배송으로 함께 줄여요</p>
        </div>

        <div className="m-chips">
          <button type="button" className="m-chip active" onClick={() => navigate("/products")}>
            전체
          </button>
          {categories.map((c) => (
            <button key={c.id} type="button" className="m-chip" onClick={() => navigate(`/products?categoryId=${c.id}`)}>
              {c.name}
            </button>
          ))}
        </div>

        <ol className="m-home-steps">
          {mobileSteps.map((s) => (
            <li key={s.no}>
              <span>{s.no}</span>
              {s.label}
            </li>
          ))}
        </ol>

        <div className="m-home-section-head">
          <h2>모집 중인 공동구매</h2>
          <Link to="/products?groupBuyStatus=OPEN">더보기</Link>
        </div>

        {error ? (
          <p className="m-home-empty">{getErrorMessage(error)}</p>
        ) : products === null ? (
          <p className="m-home-empty">불러오는 중이에요...</p>
        ) : products.length === 0 ? (
          <p className="m-home-empty">모집 중인 공동구매가 없어요.</p>
        ) : (
          <ul className="product-grid">
            {products.map((p) => (
              <li key={p.productId} className="product-card">
                <Image {...toCardProps(p)} category={undefined} showRemaining={false} />
              </li>
            ))}
          </ul>
        )}
      </main>
      <MobileTabBar active="home" />
    </div>
  );
}


function Home() {
  const isMobile = useIsMobile();
  const [title, setTitle] = useState("");
  if (isMobile) return <MobileHome />;
  return (
    <>
      <header className="App-header">
        <div className="header-left">
          <p className="logo">로고</p>
          <div className="search-box">
            <Search size={10} className="search-icon" />
            <input className="search-input"
              type="text"
              value={title}
              onChange={(e) => setTitle(e.target.value)}
              placeholder="품번, 키워드로 검색" />
          </div>
        </div>

        <nav className="header-right">
          <HeaderIcon />
        </nav>
      </header>
      <div>
      <Category />
      </div>

    <div className="banner-row">
      <div className="main-box">
        <div>
          <h2 className="text-[26px] font-bold leading-snug">해외 한정판,</h2>
          <h2 className="text-[26px] font-bold leading-snug">배송비는 함께 나눠요</h2>
        </div>
        <button type="button" className="main-btn">공동구매 보기</button>
      </div>

      <div className="price-box">
      <p className="text-xs text-gray-500">참여자들이 아낀 배송비</p>
      <p className="text-[26px] font-bold text-green-700">￦1,480,000</p>
      <p className="text-xs text-gray-500">평균 절감율 72%</p>
      </div>
    </div>
     
     <div>
      <Step />
     </div>

    <div className="mt-7 ml-7">
     <p className="font-bold text-lg">모집 중인 공동구매</p>
      <Image />
     </div>
      </>
  );
}

export default Home;