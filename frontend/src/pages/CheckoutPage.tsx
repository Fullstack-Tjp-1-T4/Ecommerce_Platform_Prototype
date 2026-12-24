import { useEffect, useRef, useState, type ChangeEvent } from 'react';
import { flushSync } from 'react-dom';
import { useNavigate, useSearchParams } from 'react-router-dom';
import AddressSearchDialog, { type SelectedAddress } from '../components/AddressSearchDialog';
import OrderItemImage from '../components/OrderItemImage';
import { loginPath } from '../api/auth';
import { fetchCart } from '../api/cart';
import { getErrorMessage, isAbortError, isLoginRequiredError } from '../api/client';
import { readCart, type CartItem } from './cartStorage';
import { CUSTOMS_CODE_REQUIRED, isValidCustomsCode, keepCustomsCode, normalizeCustomsCode } from './customsCodeMemory';
import PcHeader from '../components/PcHeader';
import { MobileHeader, MobileTabBar } from '../components/MobileLayout';
import useIsMobile from '../hooks/useIsMobile';
import './shop.css';
import './CheckoutPage.css';

type PaymentMethod = '토스 페이' | '다른 카드로 결제';

type OrderForm = {
  name: string;
  emailId: string;
  emailDomain: string;
  phone: string;
  zipCode: string;
  address: string;
  addressDetail: string;
  receiver: string;
  receiverPhone: string;
  customsCode: string; // 개인통관고유부호 (저장하지 않음)
};

const PAYMENT_METHODS: PaymentMethod[] = ['토스 페이', '다른 카드로 결제'];

const formatPrice = (value: number) => `${value.toLocaleString('ko-KR')}원`;

const emptyForm: OrderForm = {
  name: '',
  emailId: '',
  emailDomain: '',
  phone: '',
  zipCode: '',
  address: '',
  addressDetail: '',
  receiver: '',
  receiverPhone: '',
  customsCode: '',
};

export default function CheckoutPage() {
  const isMobile = useIsMobile(); // 메인과 같은 헤더 (PC/모바일)
  const navigate = useNavigate();
  const [form, setForm] = useState<OrderForm>(emptyForm);
  const [payment, setPayment] = useState<PaymentMethod | null>(null);
  const [error, setError] = useState('');
  const [searchOpen, setSearchOpen] = useState(false);
  const [searchFailed, setSearchFailed] = useState(false); // 주소 검색을 못 불러오면 직접 입력
  const addressDetailRef = useRef<HTMLInputElement>(null);
  const customsCodeRef = useRef<HTMLInputElement>(null);
  const [customsCodeChecked, setCustomsCodeChecked] = useState(false); // 칸을 벗어나거나 [다음]을 누른 뒤부터 오류를 보여줌

  // 개인통관고유부호: 입력했으면 형식 검사, 비었으면 필수 설정일 때만 오류
  const customsCode = normalizeCustomsCode(form.customsCode);
  let customsCodeError = '';
  if (customsCode === '') {
    if (CUSTOMS_CODE_REQUIRED) customsCodeError = '개인통관고유부호를 입력해 주세요.';
  } else if (!isValidCustomsCode(customsCode)) {
    customsCodeError = '개인통관고유부호는 P와 숫자 12자리로 입력해 주세요.';
  }
  const showCustomsCodeError = customsCodeChecked && customsCodeError !== '';

  // 주문할 상품: 공동구매 상세에서 왔으면(?groupBuyId=) 그 상품만,
  // 장바구니에서 왔으면 서버 장바구니에서 지금 주문할 수 있는 상품 모두
  const [params] = useSearchParams();
  const groupBuyId = params.get('groupBuyId');
  const [items, setItems] = useState<CartItem[]>(() =>
    groupBuyId ? readCart().filter((item) => item.id === Number(groupBuyId)) : [],
  );
  const [cartStatus, setCartStatus] = useState<'loading' | 'ok' | 'error'>(groupBuyId ? 'ok' : 'loading');

  useEffect(() => {
    if (groupBuyId) return;
    const controller = new AbortController();
    fetchCart(controller.signal)
      .then((cart) => {
        setItems(cart.filter((item) => item.orderable));
        setCartStatus('ok');
      })
      .catch((err: unknown) => {
        if (isAbortError(err)) return;
        if (isLoginRequiredError(err)) {
          navigate(loginPath('/checkout'), { replace: true });
          return;
        }
        setError(getErrorMessage(err));
        setCartStatus('error');
      });
    return () => controller.abort();
  }, [groupBuyId, navigate]);

  const itemCount = items.reduce((sum, item) => sum + item.quantity, 0);
  const itemsPrice = items.reduce((sum, item) => sum + item.price * item.quantity, 0);
  const extraPrice = items.reduce((sum, item) => sum + item.shippingFee, 0); // 1인당 배송비 합계
  const orderPrice = itemsPrice + extraPrice;

  const handleChange = (e: ChangeEvent<HTMLInputElement>) => {
    const { name, value } = e.target;
    setForm((prev) => ({ ...prev, [name]: value }));
  };

  const handleAddressSelect = ({ zipCode, address }: SelectedAddress) => {
    // 창이 떠 있는 동안은 뒤 화면에 커서를 둘 수 없음 → 먼저 닫고(flushSync) 상세 주소로
    flushSync(() => {
      setForm((prev) => ({ ...prev, zipCode, address, addressDetail: '' }));
      setSearchFailed(false);
      setSearchOpen(false);
    });
    addressDetailRef.current?.focus();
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
    if (customsCodeError) {
      setCustomsCodeChecked(true); // 안내는 입력칸 바로 아래에 나옴
      customsCodeRef.current?.focus();
      return;
    }
    if (!payment) {
      setError('결제 수단을 선택해 주세요.');
      return;
    }

    // 백엔드는 주소를 한 줄로 받음 → "(우편번호) 주소, 상세 주소"
    const zipCode = form.zipCode.trim();
    const addressDetail = form.addressDetail.trim();
    const fullAddress =
      (zipCode ? `(${zipCode}) ` : '') + form.address.trim() + (addressDetail ? `, ${addressDetail}` : '');

    // 다음 단계: 주문 요약 화면 (상품·결제 수단·배송 정보를 같이 넘김. 주문 생성·결제는 주문 요약에서 함)
    // 개인통관고유부호는 방문 기록에 남지 않게 state에 넣지 않고 메모리로만 전달
    keepCustomsCode(customsCode);
    navigate('/order-summary', {
      state: {
        items,
        paymentMethod: payment,
        receiverName: form.receiver.trim(),
        receiverPhone: form.receiverPhone.trim(),
        address: fullAddress,
        hasCustomsCode: customsCode !== '',
      },
    });
  };

  return (
    <div className="checkout-screen shop">
      {isMobile ? <MobileHeader logo /> : <PcHeader showCategory={false} />}
      <main className="checkout-page">
        <h1 className="checkout-title">주문·결제</h1>

        <div className="checkout-layout">
          {/* 왼쪽: 주문자 / 배송 정보 / 결제 수단 */}
          <div className="checkout-form">
            <section className="checkout-card">
              <h2 className="card-title">주문자 정보</h2>
              <div className="field-grid">
                <label className="field">
                  <span className="field-label">이름</span>
                  <input
                    className="field-input"
                    name="name"
                    autoComplete="name"
                    placeholder="홍길동"
                    value={form.name}
                    onChange={handleChange}
                  />
                </label>

                <label className="field">
                  <span className="field-label">휴대폰</span>
                  <input
                    className="field-input"
                    name="phone"
                    type="tel"
                    autoComplete="tel"
                    placeholder="010-1234-5678"
                    value={form.phone}
                    onChange={handleChange}
                  />
                </label>

                <div className="field field-wide">
                  <span className="field-label">이메일</span>
                  <div className="email-row">
                    <input
                      className="field-input"
                      name="emailId"
                      aria-label="이메일 아이디"
                      placeholder="이메일 아이디"
                      value={form.emailId}
                      onChange={handleChange}
                    />
                    <span className="email-at">@</span>
                    <input
                      className="field-input"
                      name="emailDomain"
                      aria-label="이메일 도메인"
                      placeholder="example.com"
                      value={form.emailDomain}
                      onChange={handleChange}
                    />
                  </div>
                </div>
              </div>
            </section>

            <section className="checkout-card">
              <h2 className="card-title">배송 정보</h2>
              <div className="field-grid">
                <label className="field">
                  <span className="field-label">받는분</span>
                  <input
                    className="field-input"
                    name="receiver"
                    placeholder="받는분 이름"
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
                    placeholder="010-1234-5678"
                    value={form.receiverPhone}
                    onChange={handleChange}
                  />
                </label>

                <div className="field field-wide">
                  <span className="field-label">주소</span>
                  <div className="address-fields">
                    <div className="zip-row">
                      <input
                        className="field-input"
                        name="zipCode"
                        aria-label="우편번호"
                        placeholder="우편번호"
                        inputMode="numeric"
                        maxLength={5}
                        readOnly={!searchFailed}
                        value={form.zipCode}
                        onChange={handleChange}
                        onClick={() => !searchFailed && setSearchOpen(true)}
                      />
                      <button type="button" className="address-search-btn" onClick={() => setSearchOpen(true)}>
                        주소 검색
                      </button>
                    </div>
                    <input
                      className="field-input"
                      name="address"
                      aria-label="주소"
                      placeholder={searchFailed ? '도로명 주소를 직접 입력해 주세요' : '주소 검색을 눌러 주세요'}
                      maxLength={140}
                      readOnly={!searchFailed}
                      value={form.address}
                      onChange={handleChange}
                      onClick={() => !searchFailed && setSearchOpen(true)}
                    />
                    <input
                      ref={addressDetailRef}
                      className="field-input"
                      name="addressDetail"
                      aria-label="상세 주소"
                      autoComplete="address-line2"
                      placeholder="상세 주소 (동·호수 등)"
                      maxLength={100}
                      value={form.addressDetail}
                      onChange={handleChange}
                    />
                  </div>
                  {searchFailed && (
                    <p className="address-notice" role="status">
                      주소 검색을 불러오지 못했어요. 주소를 직접 입력해 주세요.
                    </p>
                  )}
                </div>

                <div className="field field-wide">
                  <label className="field-label" htmlFor="customsCode">
                    개인통관고유부호{' '}
                    {CUSTOMS_CODE_REQUIRED ? <span className="required-mark" aria-hidden="true">*</span> : '(선택)'}
                  </label>
                  <input
                    ref={customsCodeRef}
                    id="customsCode"
                    className="field-input"
                    type="text"
                    name="customsCode"
                    autoComplete="off"
                    placeholder="P로 시작하는 13자리 (예: P123456789012)"
                    aria-required={CUSTOMS_CODE_REQUIRED}
                    aria-invalid={showCustomsCodeError}
                    aria-describedby={showCustomsCodeError ? 'customsCodeError customsCodeHelp' : 'customsCodeHelp'}
                    value={form.customsCode}
                    onChange={handleChange}
                    onBlur={() => customsCode && setCustomsCodeChecked(true)}
                  />
                  {showCustomsCodeError && (
                    <p id="customsCodeError" className="customs-error" role="alert">
                      {customsCodeError}
                    </p>
                  )}
                  <p id="customsCodeHelp" className="customs-help">
                    받는 분 이름과 부호 명의자가 같아야 해요
                  </p>
                  <a
                    className="customs-link"
                    href="https://unipass.customs.go.kr"
                    target="_blank"
                    rel="noopener noreferrer"
                  >
                    부호가 없으신가요? 관세청에서 발급받기
                  </a>
                  {/* 면세 한도 안내: 통관은 받는 분 이름으로 하므로 한도도 사람별로 적용 */}
                  <div className="customs-duty-notice">
                    <p className="customs-duty-title">면세 한도 안내</p>
                    <ul>
                      <li>해외 상품은 받는 분 이름으로 통관되며, 면세 한도도 받는 분 기준으로 적용돼요.</li>
                      <li>
                        물품 가격이 면세 한도(일반적으로 150달러, 미국에서 오는 일반 물품은 200달러)를 넘으면
                        관세·부가세가 붙을 수 있고, 받는 분이 직접 내야 해요.
                      </li>
                      <li>같은 날 들어오는 다른 해외 구매 물품과 합쳐서 계산될 수 있어요.</li>
                    </ul>
                  </div>
                </div>
              </div>
            </section>

            <section className="checkout-card">
              <h2 className="card-title">결제 수단</h2>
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
                    <span className="payment-dot" aria-hidden="true" />
                    {method}
                  </button>
                ))}
              </div>
            </section>
          </div>

          {/* 오른쪽: 주문 요약 (PC에서는 스크롤해도 따라옴) */}
          <aside className="checkout-card checkout-summary">
            <h2 className="card-title">주문 요약</h2>

            {items.length > 0 ? (
              <ul className="summary-items">
                {items.map((item) => (
                  <li key={item.id} className="summary-item">
                    <div className="summary-item-image">
                      <OrderItemImage src={item.image} name={item.name} />
                    </div>
                    <div className="summary-item-info">
                      <p className="summary-item-name">{item.name}</p>
                      <p className="summary-item-detail">
                        <span>{item.quantity}개</span>
                        <strong>{formatPrice(item.price * item.quantity)}</strong>
                      </p>
                    </div>
                  </li>
                ))}
              </ul>
            ) : (
              <p className="summary-empty">
                {cartStatus === 'loading'
                  ? '장바구니를 불러오고 있어요...'
                  : cartStatus === 'error'
                    ? '장바구니를 불러오지 못했어요.'
                    : '주문할 상품이 없어요.'}
              </p>
            )}

            <dl className="summary-rows">
              <div className="summary-row">
                <dt>상품 금액 ({itemCount}개)</dt>
                <dd>{formatPrice(itemsPrice)}</dd>
              </div>
              <div className="summary-row">
                <dt>배송비</dt>
                <dd>{formatPrice(extraPrice)}</dd>
              </div>
              <div className="summary-row total-row">
                <dt>총 주문 금액</dt>
                <dd>{formatPrice(orderPrice)}</dd>
              </div>
            </dl>

            {error && (
              <p className="checkout-error" role="alert">
                {error}
              </p>
            )}

            <button type="button" className="next-btn" onClick={handleNext} disabled={cartStatus !== 'ok'}>
              다음
            </button>
          </aside>
        </div>
      </main>
      {isMobile && <MobileTabBar active="products" />}

      {searchOpen && (
        <AddressSearchDialog
          onSelect={handleAddressSelect}
          onClose={() => setSearchOpen(false)}
          onLoadError={() => {
            setSearchOpen(false);
            setSearchFailed(true);
          }}
        />
      )}
    </div>
  );
}
