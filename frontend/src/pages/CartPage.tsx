import { useEffect, useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { loginPath } from '../api/auth';
import { CART_ERRORS, deleteCartItem, fetchCart, updateCartQuantity, type CartEntry } from '../api/cart';
import { ApiError, getErrorMessage, isAbortError, isLoginRequiredError } from '../api/client';
import OrderItemImage from '../components/OrderItemImage';
import PcHeader from '../components/PcHeader';
import { MobileHeader, MobileTabBar } from '../components/MobileLayout';
import useIsMobile from '../hooks/useIsMobile';
import './shop.css';
import './CartPage.css';

// 한 번에 고를 수 있는 최대 수량 (상품의 1인 최대·남은 수량이 더 작으면 그 값)
const MAX_QUANTITY = 10;

// 이미 담은 수량이 최대보다 많으면 그 수량까지는 보여줌
const quantityLimit = (item: CartEntry) => Math.max(Math.min(item.maxQuantity, MAX_QUANTITY), item.quantity);

const formatPrice = (value: number) => `${value.toLocaleString('ko-KR')}원`;

export default function CartPage() {
  const isMobile = useIsMobile(); // 메인과 같은 헤더 (PC/모바일)
  const navigate = useNavigate();
  const [items, setItems] = useState<CartEntry[]>([]);
  const [status, setStatus] = useState<'loading' | 'ok' | 'login' | 'error'>('loading');
  const [error, setError] = useState('');
  const [retry, setRetry] = useState(0);
  const [saving, setSaving] = useState(false); // 수량 변경·삭제를 서버에 저장하는 중

  // 서버에 저장된 내 장바구니 (로그인 필요)
  useEffect(() => {
    const controller = new AbortController();
    fetchCart(controller.signal)
      .then((cart) => {
        setItems(cart);
        setStatus('ok');
      })
      .catch((err: unknown) => {
        if (isAbortError(err)) return;
        if (isLoginRequiredError(err)) {
          setStatus('login');
          return;
        }
        setError(getErrorMessage(err));
        setStatus('error');
      });
    return () => controller.abort();
  }, [retry]);

  // 서버에 저장된 뒤에 화면을 바꿈 (실패하면 화면은 그대로 두고 이유를 보여줌)
  const save = async (request: Promise<void>, apply: (prev: CartEntry[]) => CartEntry[]) => {
    setSaving(true);
    setError('');
    try {
      await request;
      setItems(apply);
    } catch (err) {
      if (isLoginRequiredError(err)) {
        setStatus('login');
        return;
      }
      setError(getErrorMessage(err, CART_ERRORS));
      // 다른 탭·기기에서 이미 뺀 상품이면 목록을 다시 불러옴
      if (err instanceof ApiError && err.code === 'CART_001') setRetry((n) => n + 1);
    } finally {
      setSaving(false);
    }
  };

  const changeQuantity = (id: number, quantity: number) =>
    save(updateCartQuantity(id, quantity), (prev) =>
      prev.map((item) => (item.cartItemId === id ? { ...item, quantity } : item)),
    );

  const removeItem = (id: number) =>
    save(deleteCartItem(id), (prev) => prev.filter((item) => item.cartItemId !== id));

  // 합계·결제는 지금 주문할 수 있는 상품만
  const orderItems = items.filter((item) => item.orderable);
  const totalCount = orderItems.reduce((sum, item) => sum + item.quantity, 0);
  const totalPrice = orderItems.reduce((sum, item) => sum + item.price * item.quantity, 0);

  const handleCheckout = () => {
    // 다음 단계: 주문 정보 입력 화면 (장바구니에서 주문할 수 있는 상품을 모두 주문)
    navigate('/checkout');
  };

  return (
    <div className="cart-screen shop">
      {isMobile ? <MobileHeader logo /> : <PcHeader showCategory={false} />}
      <main className="cart-main">
        <h1 className="cart-title">장바구니</h1>

        <div className="cart-layout">
          {/* 왼쪽: 상품 목록 */}
          <section className="cart-list">
            <div className="cart-bar cart-header">
              <span>
                {status !== 'ok'
                  ? '장바구니'
                  : items.length > 0
                    ? '장바구니에 상품이 있습니다'
                    : '장바구니가 비어 있습니다'}
              </span>
              <span>합계</span>
            </div>

            {status === 'loading' && (
              <p className="cart-message" role="status">장바구니를 불러오고 있어요...</p>
            )}
            {status === 'login' && (
              <div className="cart-message">
                <p>로그인하면 장바구니를 볼 수 있어요.</p>
                <Link to={loginPath('/cart-new')}>로그인하기</Link>
              </div>
            )}
            {status === 'error' && (
              <div className="cart-message" role="alert">
                <p>{error}</p>
                <button
                  type="button"
                  onClick={() => {
                    setError('');
                    setStatus('loading');
                    setRetry((n) => n + 1);
                  }}
                >
                  다시 시도
                </button>
              </div>
            )}

            {status === 'ok' && items.map((item, index) => (
              <div key={item.cartItemId}>
                {index > 0 && <div className="cart-divider" aria-hidden="true" />}

                <article className={`cart-item ${item.orderable ? '' : 'unavailable'}`}>
                  <div className="cart-item-image">
                    <OrderItemImage src={item.image} name={item.name} />
                  </div>

                  <div className="cart-item-info">
                    <p className="cart-item-name">{item.name}</p>
                    {!item.orderable && (
                      <p className="cart-item-note">지금은 주문할 수 없는 상품이에요. 합계에서 빠져요.</p>
                    )}
                    {item.orderable && item.quantity > item.maxQuantity && (
                      <p className="cart-item-note">지금은 {item.maxQuantity}개까지 주문할 수 있어요. 수량을 줄여 주세요.</p>
                    )}
                    <p className="cart-item-price">{formatPrice(item.price * item.quantity)}</p>
                    <div className="cart-item-actions">
                      <label className="cart-item-qty">
                        갯수
                        <select
                          value={item.quantity}
                          disabled={saving || !item.orderable}
                          onChange={(e) => changeQuantity(item.cartItemId, Number(e.target.value))}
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
                        disabled={saving}
                        onClick={() => removeItem(item.cartItemId)}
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
            <p className="cart-summary-label">소계({totalCount}개 항목)</p>
            <p className="cart-summary-price">{formatPrice(totalPrice)}</p>
            <button
              type="button"
              className="cart-checkout"
              onClick={handleCheckout}
              disabled={status !== 'ok' || saving || orderItems.length === 0}
            >
              결제하기
            </button>
            {status === 'ok' && error && (
              <p className="cart-error" role="alert">{error}</p>
            )}
          </aside>
        </div>
      </main>
      {isMobile && <MobileTabBar active="products" />}
    </div>
  );
}
