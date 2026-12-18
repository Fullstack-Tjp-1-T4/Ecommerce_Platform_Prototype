import { Navigate } from 'react-router-dom';

// 예전 주문서(/order) → 새 주문서 화면(/checkout, CheckoutPage)
// App.tsx의 주소는 그대로 두고, 이 주소로 들어오면 새 화면으로 바로 보냄
export default function Order() {
  return <Navigate to="/checkout" replace />;
}
