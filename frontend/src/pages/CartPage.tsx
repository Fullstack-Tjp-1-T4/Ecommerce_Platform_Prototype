import { useState } from 'react';
import { useNavigate } from 'react-router-dom';
import OrderItemImage from '../components/OrderItemImage';
import { readCart, saveCart, type CartItem } from './cartStorage';
import './CartPage.css';

// 한 번에 고를 수 있는 최대 수량 (상품의 1인 최대·남은 수량이 더 작으면 그 값)
const MAX_QUANTITY = 10;

// 이미 담은 수량이 최대보다 많으면 그 수량까지는 보여줌
const quantityLimit = (item: CartItem) => Math.max(Math.min(item.maxQuantity, MAX_QUANTITY), item.quantity);

const formatPrice = (value: number) => `${value.toLocaleString('ko-KR')}원`;

export default function CartPage() {
  const navigate = useNavigate();
  const [items, setItems] = useState<CartItem[]>(readCart);

  // 화면과 저장된 장바구니를 같이 바꿈
  const update = (next: CartItem[]) => {
    setItems(next);
    saveCart(next);
  };

  const changeQuantity = (id: number, quantity: number) => {
    update(items.map((item) => (item.id === id ? { ...item, quantity } : item)));
  };

  const totalCount = items.reduce((sum, item) => sum + item.quantity, 0);
  const totalPrice = items.reduce((sum, item) => sum + item.price * item.quantity, 0);

  const handleCheckout = () => {
    // 다음 단계: 주문 정보 입력 화면 (장바구니에 담긴 상품을 모두 주문)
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
                {index > 0 && <div className="cart-divider" aria-hidden="true" />}

                <article className="cart-item">
                  <div className="cart-item-image">
                    <OrderItemImage src={item.image} name={item.name} />
                  </div>

                  <div className="cart-item-info">
                    <p className="cart-item-name">{item.name}</p>
                    <p className="cart-item-price">{formatPrice(item.price * item.quantity)}</p>
                    <div className="cart-item-actions">
                      <label className="cart-item-qty">
                        갯수
                        <select
                          value={item.quantity}
                          onChange={(e) => changeQuantity(item.id, Number(e.target.value))}
                        >
                          {Array.from({ length: quantityLimit(item) }, (_, i) => i + 1).map((n) => (
                            <option key={n} value={n}>
                              {n}
                            </option>
                          ))}
                        </select>
                      </label>
                      <button
                        type="button"
                        className="cart-item-remove"
                        aria-label={`${item.name} 삭제`}
                        onClick={() => update(items.filter((other) => other.id !== item.id))}
                      >
                        삭제
                      </button>
                    </div>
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
