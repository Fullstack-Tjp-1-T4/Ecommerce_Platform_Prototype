import { Image as ImageIcon } from "lucide-react";
import SafeImage from "./SafeImage";

// 장바구니·주문 요약·구매 완료의 상품 사진 (크기는 각 화면 CSS의 img·span 규칙)
// 사진이 없거나 못 불러오면 공동구매 상세와 같은 회색 아이콘 자리를 보여줌
export default function OrderItemImage({ src, name }: { src?: string; name: string }) {
  return (
    <SafeImage
      src={src}
      alt={name}
      fallback={
        <span
          role="img"
          aria-label={`${name} (사진 없음)`}
          style={{ display: "flex", alignItems: "center", justifyContent: "center", color: "white", backgroundColor: "gray" }}
        >
          <ImageIcon size={24} />
        </span>
      }
    />
  );
}
