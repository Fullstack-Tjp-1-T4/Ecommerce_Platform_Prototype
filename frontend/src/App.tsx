import { Routes, Route, useLocation } from "react-router-dom";
import Home from "./pages/Home";
import ProductList from "./pages/ProductList";
import ProductDetail from "./pages/ProductDetail";
import MyPage from "./pages/MyPage";
import ProductCreate from "./pages/ProductCreate";
import ProductEdit from "./pages/ProductEdit";
import ComingSoon from "./pages/ComingSoon";
import Signup from "./pages/Signup";
import Cart from "./pages/Cart";
import Order from "./pages/Order";
import OrderHistory from "./pages/OrderHistory";
import Payment from "./pages/Payment";
import PaymentSuccess from "./pages/PaymentSuccess";
import PaymentFail from "./pages/PaymentFail";
import ErrorBoundary from "./components/ErrorBoundary";

function App() {
  const location = useLocation();
  return (
    // 화면 오류가 나도 전체가 하얗게 사라지지 않게 감쌈 (주소가 바뀌면 다시 그림)
    <ErrorBoundary resetKey={location.pathname}>
      <Routes>
        <Route path="/" element={<Home />} />
        <Route path="/products" element={<ProductList />} />
        <Route path="/products/:productId" element={<ProductDetail />} />
        <Route path="/mypage" element={<MyPage />} />
        <Route path="/review" element={<MyPage />} />
        <Route path="/admin/products" element={<ProductCreate />} />
        <Route path="/admin/products/:productId" element={<ProductEdit />} />
        <Route path="/signup" element={<Signup />} />
        <Route path="/cart" element={<Cart />} />
        <Route path="/order" element={<Order />} />
        <Route path="/orders" element={<OrderHistory />} />
        <Route path="/payment" element={<Payment />} />
        {/* 토스페이먼츠 successUrl / failUrl */}
        <Route path="/payment/success" element={<PaymentSuccess />} />
        <Route path="/payment/fail" element={<PaymentFail />} />
        {/* 백엔드 API는 있지만 화면은 아직 없음 */}
        <Route path="/login" element={<ComingSoon title="로그인" message="로그인 화면은 준비 중이에요." />} />
        <Route path="*" element={<ComingSoon title="페이지를 찾을 수 없어요" message="주소를 다시 확인해 주세요." />} />
      </Routes>
    </ErrorBoundary>
  );
}

export default App;
