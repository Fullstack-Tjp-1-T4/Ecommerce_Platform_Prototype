import { useEffect, useState } from 'react';
import { useLocation, useNavigate } from 'react-router-dom';
import { ANONYMOUS, loadTossPayments } from '@tosspayments/tosspayments-sdk';
import { USE_MOCK, getErrorMessage } from '../api/client';
import { createOrder } from '../api/orders';
import {
  clearPendingPayment,
  readPendingPayment,
  savePendingPayment,
  type PendingPayment,
  type PendingPaymentItem,
} from './paymentStorage';
import './OrderSummaryPage.css';

type OrderItem = PendingPaymentItem & {
  groupBuyId: number; // 주문 생성 API에 보낼 공동구매 id
};

type OrderSummaryPageProps = {
  items?: OrderItem[];
  extraPrice?: number;
  paymentMethod?: string;
};

// 주문 화면(/checkout)에서 넘어오는 값
type CheckoutState = {
  paymentMethod?: string;
  receiverName?: string;
  receiverPhone?: string;
  address?: string;
};

// TODO: 이전 단계(장바구니, 결제 정보 입력)에서 넘어온 실제 주문 데이터로 교체
//       groupBuyId도 지금은 예시 값이라, 백엔드에 있는 모집 중 공동구매 id로 바꿔야 주문이 만들어짐
const sampleItems: OrderItem[] = [
  { id: 1, groupBuyId: 1, name: '치이카와 ChiiPla 가르마와 자전거', price: 20000, quantity: 1, image: '/product.jpg' },
  { id: 2, groupBuyId: 2, name: '치이카와 ChiiPla 가르마와 자전거', price: 20000, quantity: 1, image: '/product.jpg' },
];

// 토스 결제창(API 개별 연동) 클라이언트 키: test_ck_로 시작 (test_gck_는 결제위젯용이라 승인 때 실패함)
// frontend/.env.local 에 VITE_TOSS_CLIENT_KEY=test_ck_... 로 넣음
const TOSS_CLIENT_KEY = ((import.meta.env.VITE_TOSS_CLIENT_KEY as string | undefined) ?? '').trim();

// 결제 수단 이름 → 토스 결제창 옵션
//   토스 페이: 카드 결제창 대신 토스페이 앱을 바로 엶 / 그 외: 일반 카드 결제창
const tossCardOption = (methodLabel: string) =>
  methodLabel === '토스 페이' ? { flowMode: 'DIRECT' as const, easyPay: 'TOSSPAY' } : undefined;

const formatPrice = (value: number) => `${value.toLocaleString('ko-KR')}원`;

export default function OrderSummaryPage({
  items = sampleItems,
  extraPrice = 0,
  paymentMethod,
}: OrderSummaryPageProps) {
  const navigate = useNavigate();
  const location = useLocation();
  const checkout = (location.state as CheckoutState | null) ?? {};
  const [error, setError] = useState('');
  const [loading, setLoading] = useState(false);

  // 주문 화면에서 새로 넘어왔으면 이전에 만들어 둔 결제 대기 주문은 버림 (새 배송 정보로 새 주문)
  useEffect(() => {
    if (location.state) clearPendingPayment();
  }, [location.state]);

  // 결제 수단: props → 주문 화면에서 고른 값 → (결제 실패 화면에서 다시 결제하러 왔을 때) 저장해 둔 값
  const selectedPayment =
    paymentMethod ?? checkout.paymentMethod ?? readPendingPayment()?.methodLabel;

  const itemCount = items.reduce((sum, item) => sum + item.quantity, 0);
  const itemsPrice = items.reduce((sum, item) => sum + item.price * item.quantity, 0);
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

    const order = await createOrder({
      items: items.map((item) => ({ groupBuyId: item.groupBuyId, quantity: item.quantity })),
      receiverName,
      receiverPhone,
      address,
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

  const handlePay = async () => {
    setError('');

    // 백엔드 주소가 없으면(npm run dev + VITE_API_BASE_URL 없음) 결제 없이 화면만 넘어감
    if (USE_MOCK) {
      alert('백엔드 주소(VITE_API_BASE_URL)가 없어 실제 결제 없이 다음 화면으로 넘어갑니다.');
      navigate('/purchase-complete');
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
      setError(getErrorMessage(err, { ORDER_002: '남은 수량이 부족해요.', GROUP_BUY_004: '모집이 끝난 공동구매예요.' }));
      setLoading(false);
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
    <div className="order-summary-screen">
      <main className="order-summary-main">
        <section className="order-card">
          <h1 className="order-title">주문 요약</h1>

          <div className="order-box">
            {/* 왼쪽: 주문 상품 */}
            <ul className="order-items">
              {items.map((item) => (
                <li key={item.id} className="order-item">
                  <div className="order-item-image">
                    {item.image ? <img src={item.image} alt={item.name} /> : <span>이미지</span>}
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

            {/* 오른쪽: 금액 요약 */}
            <dl className="order-price-box">
              <div className="order-row">
                <dt>항목({itemCount})</dt>
                <dd>{formatPrice(itemsPrice)}</dd>
              </div>
              <div className="order-row">
                <dt>주문</dt>
                <dd>{formatPrice(orderPrice)}</dd>
              </div>
              <div className="order-row">
                <dt>기타</dt>
                <dd>{formatPrice(extraPrice)}</dd>
              </div>
              <div className="order-row payment-row">
                <dt>결제 수단-</dt>
                <dd>{selectedPayment ?? ''}</dd>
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
    </div>
  );
}
