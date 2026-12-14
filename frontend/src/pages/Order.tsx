import { useRef, useState, type ChangeEvent, type FormEvent } from "react";
import { useNavigate } from "react-router-dom";
import { Image as ImageIcon } from "lucide-react";
import PageHeader from "../components/PageHeader";
import { USE_MOCK, getErrorMessage } from "../api/client";
import { createOrder, type OrderCreateResponse } from "../api/orders";
import { clearPendingPayment, won } from "./paymentStorage";
import "./Order.css";

// 주문 상품 예시 데이터 (서버 연동 전)
// TODO: 상세·장바구니에서 넘어온 상품으로 교체. groupBuyId는 예시 값이라 백엔드에 있는 모집 중 공동구매 id여야 주문이 만들어짐
const product = { groupBuyId: 1, name: "닌텐도 switch 본체 셀렉트 원 세트", price: 800000, image: "" };
const SHIPPING_FEE = 0;
const COUPON_DISCOUNT = 0; // 쿠폰별 할인 금액이 정해지지 않아 0원
const quantities = [1, 2, 3, 4, 5];
const domains = ["naver.com", "gmail.com", "daum.net", "kakao.com", "nate.com"];
const coupons = ["쿠폰1", "쿠폰2", "쿠폰3"];

type FieldName = "emailId" | "emailDomain" | "phone" | "placeName" | "address" | "receiver" | "tel1" | "tel2" | "tel3";
const NUMERIC_FIELDS: FieldName[] = ["phone", "tel1", "tel2", "tel3"];

const initialForm: Record<FieldName, string> = {
  emailId: "", emailDomain: "", phone: "", placeName: "", address: "", receiver: "", tel1: "", tel2: "", tel3: "",
};

export default function Order() {
  const navigate = useNavigate();
  const [qty, setQty] = useState(1);
  const [form, setForm] = useState(initialForm);
  const [domainSelect, setDomainSelect] = useState("");
  const [selectedCoupon, setSelectedCoupon] = useState<string | null>(null);
  const [submitting, setSubmitting] = useState(false);
  const inputs = useRef<Partial<Record<FieldName, HTMLInputElement | null>>>({});

  const orderPrice = product.price * qty;

  // 입력칸 공통: 숫자 칸에는 숫자만 남김
  const bind = (name: FieldName) => ({
    id: name,
    value: form[name],
    ref: (el: HTMLInputElement | null) => { inputs.current[name] = el; },
    onChange: (e: ChangeEvent<HTMLInputElement>) => {
      const value = NUMERIC_FIELDS.includes(name) ? e.target.value.replace(/\D/g, "") : e.target.value;
      setForm((prev) => ({ ...prev, [name]: value }));
    },
  });

  // 도메인 선택하면 @ 뒤 칸에 채우기 ("직접 입력"이면 비우고 직접 쓰게)
  const onDomainSelect = (value: string) => {
    setDomainSelect(value);
    setForm((prev) => ({ ...prev, emailDomain: value }));
    if (!value) inputs.current.emailDomain?.focus();
  };

  // 쿠폰: 하나만 고를 수 있고, 다시 누르면 선택 취소
  const toggleCoupon = (c: string) => setSelectedCoupon((prev) => (prev === c ? null : c));

  const onSubmit = async (e: FormEvent) => {
    e.preventDefault();
    const v = (name: FieldName) => form[name].trim();
    const checks: [boolean, FieldName, string][] = [
      [!!v("emailId") && /^[^\s@]+\.[^\s@]+$/.test(v("emailDomain")), "emailId", "이메일을 정확히 입력해 주세요."],
      [/^01\d{8,9}$/.test(v("phone")), "phone", "휴대폰 번호를 정확히 입력해 주세요."],
      [!!v("placeName"), "placeName", "배송지명을 입력해 주세요."],
      [!!v("address"), "address", "주소를 입력해 주세요."],
      [!!v("receiver"), "receiver", "받는분 이름을 입력해 주세요."],
      [v("tel1").length >= 2 && v("tel2").length >= 3 && v("tel3").length === 4, "tel1", "연락처를 정확히 입력해 주세요."],
    ];

    for (const [ok, name, msg] of checks) {
      if (!ok) {
        alert(msg);
        inputs.current[name]?.focus();
        return;
      }
    }

    // 백엔드 주소가 없으면(npm run dev + VITE_API_BASE_URL 없음) 예전처럼 금액만 넘겨 임시 결제창으로
    if (USE_MOCK) {
      const total = orderPrice + SHIPPING_FEE;
      navigate(`/payment?total=${total}&coupon=${COUPON_DISCOUNT}`);
      return;
    }

    // ① 주문 생성 (docs/frontend-payment-guide.md 2장): 금액·주문번호는 백엔드가 정함
    setSubmitting(true);
    try {
      const order: OrderCreateResponse = await createOrder({
        items: [{ groupBuyId: product.groupBuyId, quantity: qty }],
        receiverName: v("receiver"),
        receiverPhone: `${v("tel1")}-${v("tel2")}-${v("tel3")}`,
        address: v("address"),
      });
      clearPendingPayment(); // 이전에 결제하다 만 주문 정보는 버림
      // 결제 페이지로 응답(orderId·orderNumber·orderName·totalPrice)을 넘김
      navigate("/payment", { state: order });
    } catch (err) {
      alert(getErrorMessage(err, {
        GROUP_BUY_004: "모집이 끝난 공동구매예요.",
        GROUP_BUY_001: "공동구매를 찾을 수 없어요.",
        ORDER_002: "남은 수량이 부족해요. 수량을 줄여 주세요.",
      }));
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <>
      <PageHeader />
      <div className="order-page">
        <main className="main">
          {/* 주문 상품 */}
          <section className="order-item">
            {product.image ? (
              <img src={product.image} alt={product.name} className="item-img" />
            ) : (
              <div className="item-img empty">
                <ImageIcon size={28} />
              </div>
            )}
            <div className="item-info">
              <p className="item-name">{product.name}</p>
              <div className="item-row">
                <p className="item-price">{qty}개 {won(orderPrice)}원</p>
                <select
                  className="qty"
                  aria-label="수량"
                  value={qty}
                  onChange={(e) => setQty(Number(e.target.value))}
                >
                  {quantities.map((n) => (
                    <option key={n} value={n}>{n}개</option>
                  ))}
                </select>
              </div>
            </div>
          </section>

          {/* 주문 정보 입력 */}
          <form className="pay-form" noValidate onSubmit={onSubmit}>
            {/* 주문자 정보 */}
            <div className="form-group">
              <div className="row">
                <label className="label" htmlFor="emailId">이메일</label>
                <input type="text" className="field email-id" autoComplete="off" {...bind("emailId")} />
                <span className="at">@</span>
                <input
                  type="text"
                  className="field email-domain"
                  aria-label="이메일 도메인"
                  autoComplete="off"
                  readOnly={domainSelect !== ""}
                  {...bind("emailDomain")}
                />
              </div>
              <div className="row no-label">
                <select
                  className="field"
                  aria-label="이메일 도메인 선택"
                  value={domainSelect}
                  onChange={(e) => onDomainSelect(e.target.value)}
                >
                  <option value="">직접 입력</option>
                  {domains.map((d) => (
                    <option key={d} value={d}>{d}</option>
                  ))}
                </select>
              </div>
              <div className="row">
                <label className="label" htmlFor="phone">휴대폰</label>
                <input type="tel" className="field" placeholder="숫자만 입력해 주세요" inputMode="numeric" maxLength={11} {...bind("phone")} />
              </div>
            </div>

            {/* 배송 정보 */}
            <div className="form-group">
              <div className="row">
                <label className="label" htmlFor="placeName">배송지명</label>
                <input type="text" className="field" placeholder="예) 집, 회사" {...bind("placeName")} />
              </div>
              <div className="row">
                <label className="label" htmlFor="address">주소</label>
                <input type="text" className="field" autoComplete="street-address" {...bind("address")} />
              </div>
              <div className="row">
                <label className="label" htmlFor="receiver">받는분</label>
                <input type="text" className="field" {...bind("receiver")} />
              </div>
              <div className="row">
                <label className="label" htmlFor="tel1">연락처</label>
                <div className="tel-group">
                  <input type="tel" className="field tel" inputMode="numeric" maxLength={3} placeholder="010" {...bind("tel1")} />
                  <input type="tel" className="field tel" inputMode="numeric" maxLength={4} aria-label="연락처 가운데 자리" {...bind("tel2")} />
                  <input type="tel" className="field tel" inputMode="numeric" maxLength={4} aria-label="연락처 끝자리" {...bind("tel3")} />
                </div>
              </div>
            </div>

            {/* 결제금액 */}
            <section className="summary">
              <h2 className="summary-title">결제금액</h2>
              <dl className="summary-box">
                <div className="summary-row">
                  <dt>주문 가격</dt>
                  <dd>{won(orderPrice)}원</dd>
                </div>
                <div className="summary-row">
                  <dt>배송비</dt>
                  <dd>{won(SHIPPING_FEE)}원</dd>
                </div>
              </dl>
            </section>

            {/* 쿠폰 사용 */}
            <section className="coupon">
              <h3 className="coupon-title">쿠폰 사용</h3>
              <div className="coupon-list">
                {coupons.map((c) => (
                  <button
                    key={c}
                    type="button"
                    className="coupon-btn"
                    aria-pressed={selectedCoupon === c}
                    onClick={() => toggleCoupon(c)}
                  >
                    {c}
                  </button>
                ))}
              </div>
            </section>

            <button type="submit" className="buy-btn" disabled={submitting}>
              {submitting ? "주문 만드는 중..." : "구매하기"}
            </button>
          </form>
        </main>
      </div>
    </>
  );
}
