import { useEffect, useState } from 'react';
import { useLocation, useNavigate } from 'react-router-dom';
import { ANONYMOUS, loadTossPayments } from '@tosspayments/tosspayments-sdk';
import { USE_MOCK, clearTokens, getAccessToken, getErrorMessage, isLoginRequiredError } from '../api/client';
import { loginPath, type LoginLocationState } from '../api/auth';
import { createOrder } from '../api/orders';
import {
  clearPendingPayment,
  readPendingPayment,
  savePendingPayment,
  type PendingPayment,
} from './paymentStorage';
import { removeFromCart, type CartItem } from './cartStorage';
import { getCustomsCode } from './customsCodeMemory';
import OrderItemImage from '../components/OrderItemImage';
import type { PurchaseCompleteState } from './PaymentSuccess';
import PcHeader from '../components/PcHeader';
import { MobileHeader, MobileTabBar } from '../components/MobileLayout';
import useIsMobile from '../hooks/useIsMobile';
import './shop.css';
import './OrderSummaryPage.css';

// 주문 화면(/checkout)에서 넘어오는 값
type CheckoutState = {
  items?: CartItem[];
  paymentMethod?: string;
  receiverName?: string;
  receiverPhone?: string;
  address?: string;
  hasCustomsCode?: boolean; // 개인통관고유부호를 입력했는지 (값은 메모리에만 있음)
};

// 토스 결제창(API 개별 연동) 클라이언트 키: test_ck_로 시작 (test_gck_는 결제위젯용이라 승인 때 실패함)
// frontend/.env.local 에 VITE_TOSS_CLIENT_KEY=test_ck_... 로 넣음
const TOSS_CLIENT_KEY = ((import.meta.env.VITE_TOSS_CLIENT_KEY as string | undefined) ?? '').trim();

// 결제 수단 이름 → 토스 결제창 옵션
//   토스 페이: 카드 결제창 대신 토스페이 앱을 바로 엶 / 그 외: 일반 카드 결제창
const tossCardOption = (methodLabel: string) =>
  methodLabel === '토스 페이' ? { flowMode: 'DIRECT' as const, easyPay: 'TOSSPAY' } : undefined;

const formatPrice = (value: number) => `${value.toLocaleString('ko-KR')}원`;

export default function OrderSummaryPage() {
  const isMobile = useIsMobile(); // 메인과 같은 헤더 (PC/모바일)
  const navigate = useNavigate();
  const location = useLocation();
  const checkout = (location.state as CheckoutState | null) ?? {};
  const [error, setError] = useState('');
  const [loading, setLoading] = useState(false);

  // 주문 화면에서 새로 넘어왔으면 이전에 만들어 둔 결제 대기 주문은 버림 (새 배송 정보로 새 주문)
  useEffect(() => {
    if (location.state) clearPendingPayment();
  }, [location.state]);

  // 결제 수단·상품: 주문 화면에서 넘어온 값 → (결제 실패 화면에서 다시 결제하러 왔을 때) 저장해 둔 값
  const [saved] = useState(readPendingPayment);
  const selectedPayment = checkout.paymentMethod ?? saved?.methodLabel;
  const items = checkout.items ?? saved?.items ?? [];

  const itemCount = items.reduce((sum, item) => sum + item.quantity, 0);
  const itemsPrice = items.reduce((sum, item) => sum + item.price * item.quantity, 0);
  // 기타 = 1인당 배송비 (저장해 둔 주문이면 최종 금액에서 상품 금액을 뺀 값)
  const extraPrice = checkout.items
    ? checkout.items.reduce((sum, item) => sum + item.shippingFee, 0)
    : saved?.items?.length ? saved.amount - itemsPrice : 0;
  const orderPrice = itemsPrice + extraPrice;

  // ① 주문 생성 (이미 만들어 둔 결제 대기 주문이 있으면 그대로 다시 씀)
  const prepareOrder = async (methodLabel: string): Promise<PendingPayment | null> => {
    // 백엔드 주문으로 저장해 둔 값만 다시 씀 (기존 결제 화면이 남긴 값은 orderId가 null이라 쓰지 않음)
    const saved = readPendingPayment();
    if (saved?.orderId != null && saved.items?.length) return saved;

    const { receiverName, receiverPhone, address } = checkout;
    if (!receiverName || !receiverPhone || !address) {
      setError('배송 정보가 없어요. 주문 화면에서 다시 입력해 주세요.');
      return null;
    }

    // 새로고침하면 메모리의 개인통관고유부호가 사라짐 → 빠진 채로 주문하지 않게 다시 입력받음
    const customsCode = getCustomsCode();
    if (checkout.hasCustomsCode && !customsCode) {
      setError('개인통관고유부호가 사라졌어요. 주문 화면에서 다시 입력해 주세요.');
      return null;
    }

    const order = await createOrder({
      items: items.map((item) => ({ groupBuyId: item.id, quantity: item.quantity })),
      receiverName,
      receiverPhone,
      address,
      ...(checkout.hasCustomsCode ? { customsCode } : {}),
    });
    // 성공·실패 페이지에서 쓸 값 저장 (가이드 3장)
    const pending: PendingPayment = {
      orderId: order.orderId,         // 숫자: 취소 API용
      orderNumber: order.orderNumber, // 문자열: 토스 orderId
      orderName: order.orderName,     // 토스 결제창 orderName
      amount: order.totalPrice,       // 금액은 백엔드가 정한 값
      methodLabel,
      items: items.map(({ id, name, price, quantity, image }) => ({ id, name, price, quantity, image })),
    };
    savePendingPayment(pending);
    return pending;
  };

  // 로그인이 필요하면 로그인 화면으로 (장바구니는 그대로, 로그인 뒤 이 화면으로 배송 정보와 함께 돌아옴)
  const goLogin = () => {
    const state: LoginLocationState = {
      from: { pathname: location.pathname, search: location.search, state: location.state },
    };
    navigate(loginPath(location.pathname + location.search), { state });
  };

  const handlePay = async () => {
    setError('');

    if (items.length === 0) {
      setError('주문할 상품이 없어요. 상품을 먼저 골라 주세요.');
      return;
    }

    // 백엔드 주소가 없으면(npm run dev + VITE_API_BASE_URL 없음) 결제 없이 화면만 넘어감
    if (USE_MOCK) {
      alert('백엔드 주소(VITE_API_BASE_URL)가 없어 실제 결제 없이 다음 화면으로 넘어갑니다.');
      const state: PurchaseCompleteState = {
        orderNumber: '예시 주문',
        amount: orderPrice,
        methodLabel: selectedPayment ?? '',
        approvedAt: new Date().toISOString(),
        items,
      };
      removeFromCart(items.map((item) => item.id));
      navigate('/purchase-complete', { state });
      return;
    }
    if (!getAccessToken()) {
      goLogin();
      return;
    }
    if (!selectedPayment) {
      setError('결제 수단이 없어요. 주문 화면에서 다시 골라 주세요.');
      return;
    }
    if (!TOSS_CLIENT_KEY.startsWith('test_ck_') && !TOSS_CLIENT_KEY.startsWith('live_ck_')) {
      setError('토스 클라이언트 키(VITE_TOSS_CLIENT_KEY)를 test_ck_로 시작하는 결제창용 키로 넣어 주세요.');
      return;
    }

    setLoading(true);
    let pending: PendingPayment | null;
    try {
      pending = await prepareOrder(selectedPayment);
    } catch (err) {
      setLoading(false);
      // 토큰이 없거나 만료됨(401) → 토큰을 지우고 로그인 화면으로
      if (isLoginRequiredError(err)) {
        clearTokens();
        goLogin();
        return;
      }
      // 개인통관고유부호 오류(400 형식 틀림·미입력)는 백엔드 문구를 그대로 보여줌
      setError(getErrorMessage(err, {
        ORDER_002: '남은 수량이 부족해요.',
        GROUP_BUY_004: '모집이 끝난 공동구매예요.',
      }));
      return;
    }
    if (!pending) {
      setLoading(false);
      return;
    }

    // ② 토스 결제창(API 개별 연동) 열기
    try {
      const tossPayments = await loadTossPayments(TOSS_CLIENT_KEY);
      const payment = tossPayments.payment({ customerKey: ANONYMOUS });
      await payment.requestPayment({
        method: 'CARD',
        card: tossCardOption(pending.methodLabel),
        amount: { currency: 'KRW', value: pending.amount },
        orderId: pending.orderNumber, // 백엔드 주문 번호
        orderName: pending.orderName ?? '주문 상품',
        successUrl: `${window.location.origin}/payment/success`, // ③ 결제 승인은 PaymentSuccess에서 함
        failUrl: `${window.location.origin}/payment/fail`,
      });
      // 성공·실패 때는 위 주소로 이동하므로 여기까지 오지 않음
    } catch (err) {
      const e = err as { code?: string; message?: string };
      // 결제창을 닫으면 주문이 아직 결제 대기라 같은 주문으로 다시 결제할 수 있음 (저장값 유지)
      if (e?.code === 'USER_CANCEL') return;
      // 토스가 같은 주문 번호를 막으면 다음 결제 때 주문을 새로 만듦
      if (e?.code === 'DUPLICATED_ORDER_ID') clearPendingPayment();
      setError(`결제창을 열지 못했어요. ${e?.message ?? String(err)}`);
    } finally {
      setLoading(false);
    }
  };

  return (
    <div className="order-summary-screen shop">
      {isMobile ? <MobileHeader logo /> : <PcHeader showCategory={false} />}
      <main className="order-summary-main">
        <section className="order-card">
          <h1 className="order-title">주문 요약</h1>

          <div className="order-box">
            {/* 왼쪽: 주문 상품 (장바구니 목록처럼 연보라 머리글 + 상품 줄) */}
            <section className="order-list" aria-labelledby="order-list-title">
              <h2 id="order-list-title" className="order-list-header">
                주문 상품 {itemCount}개
              </h2>
              <ul className="order-items">
                {items.map((item) => (
                  <li key={item.id} className="order-item">
                    <div className="order-item-image">
                      <OrderItemImage src={item.image} name={item.name} />
                    </div>
                    <div className="order-item-info">
                      <p className="order-item-name">{item.name}</p>
                      <p className="order-item-detail">
                        {item.quantity}개 {formatPrice(item.price * item.quantity)}
                      </p>
                    </div>
                  </li>
                ))}
              </ul>
            </section>

            {/* 오른쪽: 금액 요약 (주문서와 같은 이름, 총 결제 금액은 #141413 박스) */}
            <dl className="order-price-box">
              <div className="order-row">
                <dt>상품 금액 ({itemCount}개)</dt>
                <dd>{formatPrice(itemsPrice)}</dd>
              </div>
              <div className="order-row">
                <dt>배송비</dt>
                <dd>{formatPrice(extraPrice)}</dd>
              </div>
              <div className="order-row payment-row">
                <dt>결제 수단</dt>
                <dd>{selectedPayment ?? ''}</dd>
              </div>
              <div className="order-row total-row">
                <dt>총 결제 금액</dt>
                <dd>{formatPrice(orderPrice)}</dd>
              </div>
            </dl>
          </div>

          {error && (
            <p className="order-error" role="alert">
              {error}
            </p>
          )}

          <div className="order-actions">
            <button type="button" className="pay-btn" onClick={handlePay} disabled={loading}>
              {loading ? '결제창 여는 중...' : '결제하기'}
            </button>
          </div>
        </section>
      </main>
      {isMobile && <MobileTabBar active="products" />}
    </div>
  );
}
