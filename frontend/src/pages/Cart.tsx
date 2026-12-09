import { useState } from "react";
import { Link } from "react-router-dom";
import { Image as ImageIcon } from "lucide-react";
import PageHeader from "../components/PageHeader";
import "./Cart.css";

type CartTab = "일반" | "기타";

// 장바구니 예시 데이터 (서버 연동 전)
const cartItems = [
  { id: 1, name: "닌텐도 switch 본체 셀렉트 원 세트", price: 800000, quantity: 1, image: "" },
];

const tabs: CartTab[] = ["일반", "기타"];

export default function Cart() {
  const [tab, setTab] = useState<CartTab>("일반");

  return (
    <>
      <PageHeader />
      <div className="cart-page">
        <main className="main">
          <section className="cart">
            {/* 상단 탭 */}
            <div className="tabs">
              {tabs.map((t) => (
                <button
                  key={t}
                  type="button"
                  className={`tab ${tab === t ? "active" : ""}`}
                  onClick={() => setTab(t)}
                >
                  {t}
                </button>
              ))}
            </div>

            {/* 상품 목록 */}
            <div className="cart-list">
              {cartItems.map((item) => (
                <div key={item.id} className="cart-item">
                  {item.image ? (
                    <img src={item.image} alt={item.name} className="item-img" />
                  ) : (
                    <div className="item-img empty">
                      <ImageIcon size={28} />
                    </div>
                  )}
                  <div className="item-info">
                    <p className="item-name">{item.name}</p>
                    <p className="item-price">
                      {item.quantity}개 {(item.price * item.quantity).toLocaleString("ko-KR")}원
                    </p>
                  </div>
                </div>
              ))}
            </div>

            {/* 옵션/수량, 구매하기 */}
            <div className="item-actions">
              <button type="button" className="action-btn option">옵션/수량</button>
              <Link to="/order" className="action-btn buy">구매하기</Link>
            </div>
          </section>

          {/* 전체 구매하기 */}
          <Link to="/order" className="buy-all">구매하기</Link>
        </main>
      </div>
    </>
  );
}
