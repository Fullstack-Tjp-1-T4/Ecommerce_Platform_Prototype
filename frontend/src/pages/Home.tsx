import { useEffect, useState } from "react";
import { Link, useNavigate } from "react-router-dom";
import "./Home.css";
import "./ProductList.css"; // 상품 카드 그리드(product-grid) 스타일
import PcHeader from "../components/PcHeader";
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

// 메인(PC·모바일 공통): 모집 중인 공동구매 (groupBuyStatus=OPEN, 모집률 높은 순)
// products가 null이면 불러오는 중
function useOpenProducts(limit: number) {
  const [products, setProducts] = useState<ProductSummary[] | null>(null);
  const [error, setError] = useState<unknown>(null);

  useEffect(() => {
    const controller = new AbortController();
    fetchProducts({ groupBuyStatus: "OPEN", sortBy: "ACHIEVEMENT_RATE" }, controller.signal)
      .then((page) => setProducts(page.content.slice(0, limit)))
      .catch((e: unknown) => {
        if (!controller.signal.aborted) setError(e);
      });
    return () => controller.abort();
  }, [limit]);

  return { products, error };
}

function MobileHome() {
  const navigate = useNavigate();
  const [keyword, setKeyword] = useState("");
  const [categories, setCategories] = useState<CategoryItem[]>([]);
  const { products, error } = useOpenProducts(4);

  useEffect(() => {
    const controller = new AbortController();
    fetchCategories(controller.signal).then(setCategories).catch(() => {});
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
            <button key={c.categoryId} type="button" className="m-chip" onClick={() => navigate(`/products?categoryId=${c.categoryId}`)}>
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
          <p className="m-home-empty">상품이 없습니다</p>
        ) : (
          <ul className="product-grid">
            {products.map((p) => (
              <li key={p.productId} className="product-card">
                <Link to={`/products/${p.productId}`} className="product-card-link">
                  <Image {...toCardProps(p)} category={undefined} showRemaining={false} />
                </Link>
              </li>
            ))}
          </ul>
        )}
      </main>
      <MobileTabBar active="home" />
    </div>
  );
}


// PC 메인의 "모집 중인 공동구매" 목록
function OpenGroupBuys() {
  const { products, error } = useOpenProducts(10); // 한 줄 5개 × 2줄
  if (error) return <p className="product-empty">{getErrorMessage(error)}</p>;
  if (products === null) return <p className="product-empty">불러오는 중이에요...</p>;
  if (products.length === 0) return <p className="product-empty">상품이 없습니다</p>;
  return (
    <ul className="product-grid">
      {products.map((p) => (
        <li key={p.productId} className="product-card">
          <Link to={`/products/${p.productId}`} className="product-card-link">
            <Image {...toCardProps(p)} />
          </Link>
        </li>
      ))}
    </ul>
  );
}

function Home() {
  const isMobile = useIsMobile();
  const navigate = useNavigate();
  if (isMobile) return <MobileHome />;
  return (
    <>
      <PcHeader />

    {/* 헤더와 같은 가운데 폭(.site-container) 안에 모두 그림 → 세로선이 맞음 */}
    <main className="site-container product-page">
    <div className="banner-row">
      <div className="main-box">
        <div>
          <h2 className="text-[26px] font-bold leading-snug">해외 한정판,</h2>
          <h2 className="text-[26px] font-bold leading-snug">배송비는 함께 나눠요</h2>
        </div>
        <button type="button" className="main-btn" onClick={() => navigate("/products?groupBuyStatus=OPEN")}>공동구매 보기</button>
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

    <div className="mt-10">
     <h2 className="mb-4 text-2xl font-extrabold text-ink">모집 중인 공동구매</h2>
      <OpenGroupBuys />
     </div>
    </main>
      </>
  );
}

export default Home;