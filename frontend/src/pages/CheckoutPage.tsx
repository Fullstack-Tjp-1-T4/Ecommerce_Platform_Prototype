import { useState, type ChangeEvent } from 'react';
import { useNavigate, useSearchParams } from 'react-router-dom';
import { readCart } from './cartStorage';
import './CheckoutPage.css';

type PaymentMethod = '토스 페이' | '카드2';

type OrderForm = {
  name: string;
  emailId: string;
  emailDomain: string;
  phone: string;
  address: string;
  receiver: string;
  receiverPhone: string;
};

const PAYMENT_METHODS: PaymentMethod[] = ['토스 페이', '카드2'];

const formatPrice = (value: number) => `${value.toLocaleString('ko-KR')}원`;

const emptyForm: OrderForm = {
  name: '',
  emailId: '',
  emailDomain: '',
  phone: '',
  address: '',
  receiver: '',
  receiverPhone: '',
};

export default function CheckoutPage() {
  const navigate = useNavigate();
  const [form, setForm] = useState<OrderForm>(emptyForm);
  const [payment, setPayment] = useState<PaymentMethod | null>(null);
  const [error, setError] = useState('');

  // 주문할 상품: 공동구매 상세에서 왔으면(?groupBuyId=) 그 상품만, 장바구니에서 왔으면 담긴 상품 모두
  const [params] = useSearchParams();
  const groupBuyId = params.get('groupBuyId');
  const [cart] = useState(readCart);
  const items = groupBuyId ? cart.filter((item) => item.id === Number(groupBuyId)) : cart;

  const itemCount = items.reduce((sum, item) => sum + item.quantity, 0);
  const itemsPrice = items.reduce((sum, item) => sum + item.price * item.quantity, 0);
  const extraPrice = items.reduce((sum, item) => sum + item.shippingFee, 0); // 기타 = 1인당 배송비
  const orderPrice = itemsPrice + extraPrice;

  const handleChange = (e: ChangeEvent<HTMLInputElement>) => {
    const { name, value } = e.target;
    setForm((prev) => ({ ...prev, [name]: value }));
  };

  const handleNext = () => {
    setError('');

    if (items.length === 0) {
      setError('주문할 상품이 없어요. 상품을 먼저 골라 주세요.');
      return;
    }

    const required: [keyof OrderForm, string][] = [
      ['name', '이름'],
      ['emailId', '이메일'],
      ['emailDomain', '이메일'],
      ['phone', '휴대폰'],
      ['address', '주소'],
      ['receiver', '받는분'],
      ['receiverPhone', '연락처'],
    ];
    const missing = required.find(([key]) => !form[key].trim());
    if (missing) {
      setError(`${missing[1]}을(를) 입력해 주세요.`);
      return;
    }
    if (!payment) {
      setError('결제 수단을 선택해 주세요.');
      return;
    }

    // 다음 단계: 주문 요약 화면 (상품·결제 수단·배송 정보를 같이 넘김. 주문 생성·결제는 주문 요약에서 함)
    navigate('/order-summary', {
      state: {
        items,
        paymentMethod: payment,
        receiverName: form.receiver.trim(),
        receiverPhone: form.receiverPhone.trim(),
        address: form.address.trim(),
      },
    });
  };

  return (
    <div className="checkout-screen">
      <main className="checkout-page">
        {/* 왼쪽: 주문자 / 배송 정보 */}
        <section className="checkout-form">
          <h1 className="checkout-title">결제</h1>

          <label className="field">
            <span className="field-label">이름</span>
            <input
              className="field-input name-input"
              name="name"
              autoComplete="name"
              value={form.name}
              onChange={handleChange}
            />
          </label>

          <div className="field email-field">
            <span className="field-label">이메일</span>
            <div className="email-row">
              <input
                className="field-input"
                name="emailId"
                aria-label="이메일 아이디"
                value={form.emailId}
                onChange={handleChange}
              />
              <span className="email-at">@</span>
              <input
                className="field-input"
                name="emailDomain"
                aria-label="이메일 도메인"
                value={form.emailDomain}
                onChange={handleChange}
              />
            </div>
          </div>

          <label className="field">
            <span className="field-label">휴대폰</span>
            <input
              className="field-input"
              name="phone"
              type="tel"
              autoComplete="tel"
              value={form.phone}
              onChange={handleChange}
            />
          </label>

          <label className="field">
            <span className="field-label">주소</span>
            <input
              className="field-input"
              name="address"
              autoComplete="street-address"
              value={form.address}
              onChange={handleChange}
            />
          </label>

          <label className="field">
            <span className="field-label">받는분</span>
            <input
              className="field-input"
              name="receiver"
              value={form.receiver}
              onChange={handleChange}
            />
          </label>

          <label className="field">
            <span className="field-label">연락처</span>
            <input
              className="field-input"
              name="receiverPhone"
              type="tel"
              value={form.receiverPhone}
              onChange={handleChange}
            />
          </label>
        </section>

        {/* 오른쪽: 주문 요약 + 결제 수단 */}
        <div className="checkout-side">
          <section className="side-card summary-card">
            <h2 className="summary-title">주문 요약</h2>

            <dl className="summary-box">
              <div className="summary-row items-row">
                <dt>항목({itemCount})</dt>
                <dd>{formatPrice(itemsPrice)}</dd>
              </div>
              <div className="summary-row">
                <dt>주문</dt>
                <dd>{formatPrice(orderPrice)}</dd>
              </div>
              <div className="summary-row">
                <dt>기타</dt>
                <dd>{formatPrice(extraPrice)}</dd>
              </div>
            </dl>

            {error && (
              <p className="checkout-error" role="alert">
                {error}
              </p>
            )}

            <button type="button" className="next-btn" onClick={handleNext}>
              다음
            </button>
          </section>

          <section className="side-card payment-card">
            <h2 className="payment-title">결제 수단</h2>
            <div className="payment-list" role="radiogroup" aria-label="결제 수단">
              {PAYMENT_METHODS.map((method) => (
                <button
                  key={method}
                  type="button"
                  role="radio"
                  aria-checked={payment === method}
                  className={`payment-btn${payment === method ? ' selected' : ''}`}
                  onClick={() => setPayment(method)}
                >
                  {method}
                </button>
              ))}
            </div>
          </section>
        </div>
      </main>
    </div>
  );
}
