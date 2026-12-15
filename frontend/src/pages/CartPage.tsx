import { useState } from 'react';
import { useNavigate } from 'react-router-dom';
import './CartPage.css';

type CartItem = {
  id: number;
  name: string;
  price: number;
  quantity: number;
  image?: string;
};

// TODO: 실제 장바구니 API 데이터로 교체
const initialItems: CartItem[] = [
  { id: 1, name: '치이카와 ChiiPla 가르마와 자전거', price: 20000, quantity: 1, image: '/product.jpg' },
  { id: 2, name: '치이카와 ChiiPla 가르마와 자전거', price: 20000, quantity: 1, image: '/product.jpg' },
];

const MAX_QUANTITY = 10;

const formatPrice = (value: number) => `${value.toLocaleString('ko-KR')}원`;

export default function CartPage() {
  const navigate = useNavigate();
  const [items, setItems] = useState<CartItem[]>(initialItems);

  const changeQuantity = (id: number, quantity: number) => {
    setItems((prev) => prev.map((item) => (item.id === id ? { ...item, quantity } : item)));
  };

  const totalCount = items.reduce((sum, item) => sum + item.quantity, 0);
  const totalPrice = items.reduce((sum, item) => sum + item.price * item.quantity, 0);

  const handleCheckout = () => {
    // 다음 단계: 주문 정보 입력 화면
    // TODO: 장바구니 상품을 주문 화면에 넘기기 (지금은 주문 화면이 자기 샘플 데이터를 씀)
    navigate('/checkout');
  };

  return (
    <div className="cart-screen">
      <main className="cart-main">
        <h1 className="cart-title">장바구니</h1>

        <div className="cart-layout">
          {/* 왼쪽: 상품 목록 */}
          <section className="cart-list">
            <div className="cart-bar cart-header">
              <span>
                {items.length > 0 ? '장바구니에 상품이 있습니다' : '장바구니가 비어 있습니다'}
              </span>
              <span>합계</span>
            </div>

            {items.map((item, index) => (
              <div key={item.id}>
                {index > 0 && <div className="cart-bar" aria-hidden="true" />}

                <article className="cart-item">
                  <div className="cart-item-image">
                    {item.image ? <img src={item.image} alt={item.name} /> : <span>이미지</span>}
                  </div>

                  <div className="cart-item-info">
                    <p className="cart-item-name">{item.name}</p>
                    <p className="cart-item-price">{formatPrice(item.price * item.quantity)}</p>
                    <label className="cart-item-qty">
                      갯수
                      <select
                        value={item.quantity}
                        onChange={(e) => changeQuantity(item.id, Number(e.target.value))}
                      >
                        {Array.from({ length: MAX_QUANTITY }, (_, i) => i + 1).map((n) => (
                          <option key={n} value={n}>
                            {n}
                          </option>
                        ))}
                      </select>
                    </label>
                  </div>
                </article>
              </div>
            ))}
          </section>

          {/* 오른쪽: 합계 */}
          <aside className="cart-summary">
            <p className="cart-summary-label">소개({totalCount}개 항목)</p>
            <p className="cart-summary-price">{formatPrice(totalPrice)}</p>
            <button
              type="button"
              className="cart-checkout"
              onClick={handleCheckout}
              disabled={items.length === 0}
            >
              결제하기
            </button>
          </aside>
        </div>
      </main>
    </div>
  );
}
