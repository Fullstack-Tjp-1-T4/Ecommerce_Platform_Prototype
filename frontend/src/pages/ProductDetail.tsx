import { useState } from "react";
import { useNavigate } from "react-router-dom";
import "./Home.css";
import "./ProductDetail.css";
import HeaderIcon from "../components/HeaderIcon";
import { Search, Image as ImageIcon } from "lucide-react";
import Category from "../components/Category";
import { MobileHeader } from "../components/MobileLayout";
import useIsMobile from "../hooks/useIsMobile";


const product = {
  name: "한정판 상품명 [상품명]",
  status: "신상",
  recruit: "모집 중",
  price: 89000,
  joined: 18,
  goal: 30,
  deadline: "2026-12-13",
  shippingSolo: 38000,  
  shippingGroup: 9500,   
  images: ["", "", "", ""], 
};


const summary = {
  avgSaving: 27300, 
  satisfaction: 4.6, 
};


const reviews = [
  {
    id: 1,
    nickname: "구매자 닉네임",
    rating: 5,
    date: "2026.11.20",
    saving: 28500,
    images: ["", ""],
    content: "택배 상자가 단단히 포장되어 왔고, 합배송 덕분에 배송비를 많이 아꼈어요.\n배송도 예상보다 빨랐어요.",
  },
  {
    id: 2,
    nickname: "구매자 닉네임",
    rating: 5,
    date: "2026.11.18",
    saving: 28500,
    images: ["", ""],
    content: "공동구매라 걱정했는데 상태도 좋고 배송비 부담이 확 줄었어요.",
  },
];
const reviewTotal = 128;


const placeholderColors = ["gray"];

function getDday(deadline: string) {
  const today = new Date();
  today.setHours(0, 0, 0, 0);
  const end = new Date(`${deadline}T00:00:00`);
  const diff = Math.round((end.getTime() - today.getTime()) / (1000 * 60 * 60 * 24));
  if (diff > 0) return `D-${diff}`;
  if (diff === 0) return "D-Day";
  return "마감";
}

function Photo({ src, index, className }: { src: string; index: number; className: string }) {
  return src ? (
    <img src={src} alt="" className={`${className} photo-img`} />
  ) : (
    <div
      className={`${className} photo-empty`}
      style={{ backgroundColor: placeholderColors[index % placeholderColors.length] }}
    >
      <ImageIcon size={className === "detail-main-photo" || className === "m-detail-photo" ? 26 : 18} />
    </div>
  );
}

// 별 5개 (점수만큼 칠함, 4.6이면 4개 + 0.6개)
function Stars({ value, size = 18 }: { value: number; size?: number }) {
  return (
    <span className="m-stars" style={{ fontSize: size }} aria-label={`5점 만점에 ${value}점`}>
      <span className="m-stars-base">★★★★★</span>
      <span className="m-stars-fill" style={{ width: `${(value / 5) * 100}%` }}>★★★★★</span>
    </span>
  );
}

export default function ProductDetail() {
  const isMobile = useIsMobile();
  const navigate = useNavigate();
  const [title, setTitle] = useState("");
  const [liked, setLiked] = useState(false);
  const [mainIndex, setMainIndex] = useState(0);

  const percent = Math.min(Math.round((product.joined / product.goal) * 100), 100);
  const saving = product.shippingSolo - product.shippingGroup;
  const savingRate = Math.round((saving / product.shippingSolo) * 100);

  // ---------------- 모바일 (M3) ----------------
  if (isMobile) {
    return (
      <div className="m-detail">
        <MobileHeader onBack={() => navigate(-1)} />

        <Photo src={product.images[0]} index={0} className="m-detail-photo" />

        <main className="m-detail-body">
          <div className="detail-badges">
            <span className="detail-badge purple">{product.status}</span>
            <span className="detail-badge green">{product.recruit}</span>
          </div>
          <h1 className="m-detail-name">{product.name}</h1>

          <div>
            <p className="m-detail-price-label">공동구매가</p>
            <p className="m-detail-price">₩{product.price.toLocaleString()}</p>
          </div>

          {/* 모집현황: 퍼센트 + 인원 + D-day (남은 수량 없음) */}
          <div>
            <div className="detail-progress-bar">
              <div className="detail-progress-fill" style={{ width: `${percent}%` }} />
            </div>
            <p className="detail-progress-text">
              <strong>{percent}%</strong> · {product.joined}/{product.goal}명 모집 · {getDday(product.deadline)}
            </p>
          </div>

          <div className="detail-calc">
            <p className="detail-calc-title">배송비 절감 계산</p>
            <div className="detail-calc-row">
              <span>개별 구매 예상 배송비</span>
              <span>₩{product.shippingSolo.toLocaleString()}</span>
            </div>
            <div className="detail-calc-row">
              <span>공동구매 실제 배송비</span>
              <span>₩{product.shippingGroup.toLocaleString()}</span>
            </div>
            <div className="detail-calc-row total">
              <span>절감액</span>
              <span>₩{saving.toLocaleString()} ({savingRate}%)</span>
            </div>
          </div>

          {/* 배송 후기: 만족도는 항목 1개, 별 5개로 표시 */}
          <section>
            <h2 className="m-detail-title">배송 후기</h2>
            <div className="m-detail-summary">
              <div className="summary-card">
                <p className="summary-label">평균 배송비 절감액</p>
                <p className="summary-value green">₩{summary.avgSaving.toLocaleString()}</p>
              </div>
              <div className="summary-card">
                <p className="summary-label">공동구매 만족도</p>
                <p className="summary-value">{summary.satisfaction} / 5</p>
                <Stars value={summary.satisfaction} />
              </div>
            </div>
          </section>

          <section>
            <h2 className="m-detail-title">실제 구매자 리뷰 ({reviewTotal})</h2>
            <ul className="review-list">
              {reviews.map((r, ri) => (
                <li key={r.id} className="review">
                  <div className="review-head">
                    <span
                      className="review-avatar"
                      style={{ backgroundColor: placeholderColors[ri % placeholderColors.length] }}
                    />
                    <div>
                      <p className="review-nickname">{r.nickname}</p>
                      <p className="review-meta">
                        <span className="review-stars">{"★".repeat(r.rating)}{"☆".repeat(5 - r.rating)}</span> {r.date}
                      </p>
                    </div>
                  </div>
                  <span className="review-saving">배송비 ₩{r.saving.toLocaleString()} 절감 인증</span>
                  <div className="review-photos">
                    {r.images.map((src, i) => (
                      <Photo key={i} src={src} index={ri + i + 2} className="m-review-photo" />
                    ))}
                  </div>
                  <p className="review-content">{r.content}</p>
                </li>
              ))}
            </ul>
          </section>
        </main>

        {/* 하단 고정 버튼 */}
        <div className="m-detail-actions">
          <button
            type="button"
            className={`detail-like ${liked ? "active" : ""}`}
            onClick={() => setLiked((v) => !v)}
          >
            {liked ? "♥ 찜" : "♡ 찜"}
          </button>
          <button type="button" className="detail-join">공동구매 참여하기</button>
        </div>
      </div>
    );
  }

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

      <main className="detail">
        <section className="detail-top">
          <div className="detail-gallery">
            <Photo src={product.images[mainIndex]} index={mainIndex} className="detail-main-photo" />
            <div className="detail-thumbs">
              {product.images.map((src, i) =>
                i === mainIndex ? null : (
                  <button key={i} type="button" className="detail-thumb-btn" onClick={() => setMainIndex(i)}>
                    <Photo src={src} index={i} className="detail-thumb" />
                  </button>
                )
              )}
            </div>
          </div>

          <div className="detail-info">
            <div className="detail-badges">
              <span className="detail-badge purple">{product.status}</span>
              <span className="detail-badge green">{product.recruit}</span>
            </div>
            <h1 className="detail-name">{product.name}</h1>
            <p className="detail-price">₩{product.price.toLocaleString()}</p>

            <div className="detail-progress">
              <div className="detail-progress-bar">
                <div className="detail-progress-fill" style={{ width: `${percent}%` }} />
              </div>
              <p className="detail-progress-text">
                <strong>{percent}%</strong> · {product.joined}/{product.goal}명 모집 · {getDday(product.deadline)}
              </p>
            </div>

            <div className="detail-calc">
              <p className="detail-calc-title">배송비 절감 계산</p>
              <div className="detail-calc-row">
                <span>개별 구매 예상 배송비</span>
                <span>₩{product.shippingSolo.toLocaleString()}</span>
              </div>
              <div className="detail-calc-row">
                <span>공동구매 실제 배송비</span>
                <span>₩{product.shippingGroup.toLocaleString()}</span>
              </div>
              <div className="detail-calc-row total">
                <span>절감액</span>
                <span>₩{saving.toLocaleString()} ({savingRate}%)</span>
              </div>
            </div>

            <div className="detail-actions">
              <button
                type="button"
                className={`detail-like ${liked ? "active" : ""}`}
                onClick={() => setLiked((v) => !v)}
              >
                {liked ? "♥ 찜" : "♡ 찜"}
              </button>
              <button type="button" className="detail-join">공동구매 참여하기</button>
            </div>
          </div>
        </section>

        <section className="detail-section">
          <h2 className="detail-section-title">배송 후기</h2>
          <div className="detail-summary">
            <div className="summary-card">
              <p className="summary-label">평균 배송비 절감액</p>
              <p className="summary-value green">₩{summary.avgSaving.toLocaleString()}</p>
            </div>
            <div className="summary-card">
              <p className="summary-label">공동구매 만족도</p>
              <p className="summary-value">
                <span className="summary-star">★</span> {summary.satisfaction} / 5
              </p>
              <div className="summary-bar">
                <div className="summary-bar-fill" style={{ width: `${(summary.satisfaction / 5) * 100}%` }} />
              </div>
            </div>
          </div>
        </section>

        <section className="detail-section">
          <h2 className="detail-section-title">실제 구매자 리뷰 ({reviewTotal})</h2>
          <ul className="review-list">
            {reviews.map((r, ri) => (
              <li key={r.id} className="review">
                <div className="review-head">
                  <span
                    className="review-avatar"
                    style={{ backgroundColor: placeholderColors[ri % placeholderColors.length] }}
                  />
                  <div>
                    <p className="review-nickname">{r.nickname}</p>
                    <p className="review-meta">
                      <span className="review-stars">{"★".repeat(r.rating)}{"☆".repeat(5 - r.rating)}</span> {r.date}
                    </p>
                  </div>
                </div>
                <span className="review-saving">배송비 ₩{r.saving.toLocaleString()} 절감 인증</span>
                <div className="review-photos">
                  {r.images.map((src, i) => (
                    <Photo key={i} src={src} index={ri + i + 2} className="review-photo" />
                  ))}
                </div>
                <p className="review-content">{r.content}</p>
              </li>
            ))}
          </ul>
        </section>
      </main>
    </>
  );
}
