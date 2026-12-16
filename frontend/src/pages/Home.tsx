import { useEffect, useState } from "react";
import { Link, useNavigate } from "react-router-dom";
import "./Home.css";
import "./ProductList.css"; // 상품 카드 그리드(product-grid) 스타일
import "./shop.css";
import PcHeader from "../components/PcHeader";
import Step from "../components/Step";
import Image from "../components/Image";
import { MobileHeader, MobileTabBar } from "../components/MobileLayout";
import useIsMobile from "../hooks/useIsMobile";
import { ddayText, fetchCategories, fetchProducts, toCardProps, type Category as CategoryItem, type ProductSummary } from "../api/products";
import { getErrorMessage } from "../api/client";
import SafeImage from "../components/SafeImage";
import { ArrowRight, Image as ImageIcon } from "lucide-react";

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
    <div className="m-page shop">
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

// PC 메인 히어로 오른쪽: 지금 모집률이 가장 높은 공동구매 1건 (실제 상품 사진·숫자)
function FeaturedGroupBuy({ product }: { product: ProductSummary | undefined }) {
  if (!product) return <div className="home-feature home-feature-empty" aria-hidden="true" />;
  const card = toCardProps(product);
  const g = product.groupBuy;
  const percent = Math.min(Math.round(g?.achievementRate ?? 0), 100);
  return (
    <Link to={`/products/${product.productId}`} className="home-feature">
      <div className="home-feature-media">
        <SafeImage
          src={card.image}
          alt={product.name}
          className="home-feature-img"
          fallback={
            <div className="home-feature-img home-feature-img-empty" role="img" aria-label="이미지 준비 중">
              <ImageIcon size={40} strokeWidth={1.25} />
            </div>
          }
        />
      </div>
      <div className="home-feature-body">
        <p className="home-feature-label">모집률 1위</p>
        <p className="home-feature-name">{product.name}</p>
        {g && (
          <>
            <p className="home-feature-price">₩{g.itemPrice.toLocaleString()}</p>
            <div className="home-feature-bar" aria-hidden="true">
              <div style={{ width: `${percent}%` }} />
            </div>
            <p className="home-feature-meta">
              <strong>{percent}%</strong> · {g.participantCount}/{g.targetCount}명 · {ddayText(g)}
            </p>
          </>
        )}
      </div>
    </Link>
  );
}

// PC 메인의 "모집 중인 공동구매" 목록 (히어로에 보여준 1건은 빼고)
function OpenGroupBuys({ products, error }: { products: ProductSummary[] | null; error: unknown }) {
  if (error) return <p className="product-empty">{getErrorMessage(error)}</p>;
  if (products === null) return <p className="product-empty">불러오는 중이에요...</p>;
  if (products.length === 0) return <p className="product-empty">지금 모집 중인 공동구매가 없어요.</p>;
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
  if (isMobile) return <MobileHome />;
  return <PcHome />;
}

function PcHome() {
  const navigate = useNavigate();
  const { products, error } = useOpenProducts(11); // 히어로 1건 + 한 줄 5개 × 2줄
  const featured = products?.[0];
  const rest = products ? products.slice(1) : null;
  return (
    <div className="shop">
      <PcHeader />

      {/* 헤더와 같은 가운데 폭(.site-container) 안에 모두 그림 → 세로선이 맞음 */}
      <main className="site-container product-page home">
        <section className="home-hero" aria-labelledby="home-hero-title">
          <div className="home-hero-text">
            <h1 id="home-hero-title" className="home-hero-title">
              해외 한정판,
              <br />
              배송비는 함께 나눠요
            </h1>
            <p className="home-hero-desc">
              같은 상품을 원하는 사람이 모일수록 1인 배송비가 내려가요. 목표 인원이 모이지 않으면 결제 금액은 전액 환불돼요.
            </p>
            <div className="home-hero-actions">
              <button type="button" className="shop-btn primary" onClick={() => navigate("/products?groupBuyStatus=OPEN")}>
                공동구매 보기
              </button>
              <Link to="/products" className="shop-btn ghost">
                전체 상품 보기
              </Link>
            </div>
            <p className="home-hero-saved">
              지금까지 참여자들이 아낀 배송비 <strong>₩1,480,000</strong>
              <span aria-hidden="true">·</span>
              평균 절감률 <strong>72%</strong>
            </p>
          </div>
          <FeaturedGroupBuy product={featured} />
        </section>

        <section className="home-section" aria-labelledby="home-steps-title">
          <h2 id="home-steps-title" className="home-section-title">
            공동구매는 이렇게 진행돼요
          </h2>
          <Step />
        </section>

        <section className="home-section" aria-labelledby="home-open-title">
          <div className="home-section-head">
            <h2 id="home-open-title" className="home-section-title">
              모집 중인 공동구매
            </h2>
            <Link to="/products?groupBuyStatus=OPEN" className="shop-link">
              전체 보기
              <ArrowRight size={15} aria-hidden="true" />
            </Link>
          </div>
          <OpenGroupBuys products={rest} error={error} />
        </section>
      </main>
    </div>
  );
}

export default Home;
