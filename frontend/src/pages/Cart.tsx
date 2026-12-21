import { Navigate } from 'react-router-dom';

// 예전 장바구니(/cart) → 새 장바구니 화면(/cart-new, CartPage)
// App.tsx의 주소는 그대로 두고, 이 주소로 들어오면 새 화면으로 바로 보냄
export default function Cart() {
  return <Navigate to="/cart-new" replace />;
}
