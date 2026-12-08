import { User, ShoppingCart } from "lucide-react";

export default function Header() {
  return (
    <header className="flex flex-row items-center justify-end gap-6 px-12 py-4 text-sm text-ink">
      <a href="#" className="login">로그인</a>
      <a href="#" className="flex flex-row items-center gap-1.5">
        <User size={17} />
        마이페이지
      </a>
      <a href="#" className="flex flex-row items-center gap-1.5">
        <ShoppingCart size={17} />
        장바구니
      </a>
    </header>
  );
}