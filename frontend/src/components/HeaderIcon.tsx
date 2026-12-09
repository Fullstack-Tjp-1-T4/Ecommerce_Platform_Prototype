import { Link } from "react-router-dom";
import { User, ShoppingCart } from "lucide-react";

export default function Header() {
  return (
    <header className="flex flex-row items-center justify-end gap-6 px-12 py-4 text-sm text-ink">
      <Link to="/login" className="login">로그인</Link>
      <a href="#" className="flex flex-row items-center gap-1.5">
        <User size={17} />
        마이페이지
      </a>
      <Link to="/cart" className="flex flex-row items-center gap-1.5">
        <ShoppingCart size={17} />
        장바구니
      </Link>
    </header>
  );
}