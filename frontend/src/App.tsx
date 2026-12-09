import { Routes, Route, useLocation } from "react-router-dom";
import Home from "./pages/Home";
import ProductList from "./pages/ProductList";
import ProductDetail from "./pages/ProductDetail";
import MyPage from "./pages/MyPage";
import ProductCreate from "./pages/ProductCreate";
import ProductEdit from "./pages/ProductEdit";
import ComingSoon from "./pages/ComingSoon";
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
        {/* 백엔드 API는 있지만 화면은 아직 없음 */}
        <Route path="/login" element={<ComingSoon title="로그인" message="로그인 화면은 준비 중이에요." />} />
        <Route path="/cart" element={<ComingSoon title="장바구니" message="장바구니 화면은 준비 중이에요." />} />
        <Route path="*" element={<ComingSoon title="페이지를 찾을 수 없어요" message="주소를 다시 확인해 주세요." />} />
      </Routes>
    </ErrorBoundary>
  );
}

export default App;
