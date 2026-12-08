import { Routes, Route } from "react-router-dom";
import Home from "./pages/Home";
import ProductList from "./pages/ProductList";
import ProductDetail from "./pages/ProductDetail";
import MyPage from "./pages/MyPage";

function App() {
  return (
    <Routes>
      <Route path="/" element={<Home />} />
      <Route path="/products" element={<ProductList />} />
      <Route path="/products/detail" element={<ProductDetail />} />
      <Route path="/mypage" element={<MyPage />} />
      <Route path="/review" element={<MyPage />} />
    </Routes>
  );
}

export default App;
