import { Fragment } from 'react';
import { Link, useLocation } from 'react-router-dom';
import OrderItemImage from '../components/OrderItemImage';
import type { PurchaseCompleteState } from './PaymentSuccess';
import PcHeader from '../components/PcHeader';
import { MobileHeader, MobileTabBar } from '../components/MobileLayout';
import useIsMobile from '../hooks/useIsMobile';
import './shop.css';
import './PurchaseCompletePage.css';

type PurchasedItem = {
  id: number;
  name: string;
  price: number;
  quantity: number;
  purchasedAt: Date;
  image?: string;
};

type PurchaseCompletePageProps = {
  items?: PurchasedItem[];
};

// TODO: 실제 주문 내역 API 데이터로 교체
const sampleItems: PurchasedItem[] = [
  { id: 1, name: '치이카와 ChiiPla 가르마와 자전거', price: 20000, quantity: 1, purchasedAt: new Date(), image: '/product.jpg' },
  { id: 2, name: '치이카와 ChiiPla 가르마와 자전거', price: 20000, quantity: 1, purchasedAt: new Date(), image: '/product.jpg' },
];

const formatPrice = (value: number) => `${value.toLocaleString('ko-KR')}원`;

// 예: 2026. 12.11
const formatDate = (date: Date) => {
  const mm = String(date.getMonth() + 1).padStart(2, '0');
  const dd = String(date.getDate()).padStart(2, '0');
  return `${date.getFullYear()}. ${mm}.${dd}`;
};

export default function PurchaseCompletePage({ items: itemsProp }: PurchaseCompletePageProps) {
  const isMobile = useIsMobile(); // 메인과 같은 헤더 (PC/모바일)
  // 결제 승인(PaymentSuccess)이 끝나면 승인 결과와 결제한 상품을 들고 이리로 옴
  const location = useLocation();
  const paid = location.state as PurchaseCompleteState | null;

  // 보여줄 상품: props → 방금 결제한 상품 → 예시 데이터
  const items: PurchasedItem[] =
    itemsProp ??
    (paid ? paid.items.map((item) => ({ ...item, purchasedAt: new Date(paid.approvedAt) })) : sampleItems);

  return (
    <div className="purchase-screen shop">
      {isMobile ? <MobileHeader logo /> : <PcHeader showCategory={false} />}
      <main className="purchase-page">
        <h1 className="purchase-title">구매상품</h1>

        {paid && (
          <dl className="purchase-result">
            <div>
              <dt>주문번호</dt>
              <dd>{paid.orderNumber}</dd>
            </div>
            <div>
              <dt>결제수단</dt>
              <dd>{paid.methodLabel}</dd>
            </div>
            <div>
              <dt>결제 금액</dt>
              <dd>{formatPrice(paid.amount)}</dd>
            </div>
          </dl>
        )}

        <section className="purchase-list">
          <div className="purchase-bar purchase-header">
            {items.length > 0 ? '구매한 상품 리스트 입니다.' : '구매한 상품이 없습니다.'}
          </div>

          {items.map((item, index) => (
            <Fragment key={item.id}>
              {index > 0 && <div className="purchase-bar" aria-hidden="true" />}

              <article className="purchase-item">
                <div className="purchase-item-image">
                  <OrderItemImage src={item.image} name={item.name} />
                </div>

                <div className="purchase-item-info">
                  <p className="purchase-item-name">{item.name}</p>
                  <p className="purchase-item-detail">
                    {item.quantity}개 {formatPrice(item.price * item.quantity)}
                  </p>
                </div>

                <p className="purchase-item-date">{formatDate(item.purchasedAt)} 구매 완료</p>
              </article>
            </Fragment>
          ))}
        </section>

        <Link to="/" className="purchase-home">
          메인으로 돌아가기
        </Link>
      </main>
      {isMobile && <MobileTabBar active="products" />}
    </div>
  );
}
