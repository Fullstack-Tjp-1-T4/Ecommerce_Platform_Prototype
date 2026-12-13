import "./ShippingTierTable.css";
import { currentTierIndex, tierLabel, type GroupBuyStatus, type ShippingTierInfo } from "../api/products";

// 인원 구간별 1인 배송비 표 (상품 상세·공동구매 상세가 같이 씀)
//   - 지금 참여 인원이 속한 구간을 강조
//   - 모집 중: "지금 참여하면 N번째 · 1인 배송비 ₩X"(perPersonShippingFee = 참여 인원 + 1명 기준)
//             "N명 더 모이면 1인 배송비 ₩X" (nextTierParticipantsNeeded·nextTierShippingFee)
//   - 목표 달성 마감 후: finalShippingFee를 "확정 배송비"로 표시
// 응답에 구간 정보(shippingFeeTiers)가 없으면(구간 배송비가 없는 백엔드) 아무것도 그리지 않음
type Props = {
    g: ShippingTierInfo & { participantCount: number; status: GroupBuyStatus; perPersonShippingFee: number };
    compact?: boolean; // 모바일·좁은 칸: 글씨를 조금 작게
};

export default function ShippingTierTable({ g, compact = false }: Props) {
    const tiers = g.shippingFeeTiers;
    if (!tiers || tiers.length === 0) return null;

    const current = currentTierIndex(tiers, g.participantCount);
    const confirmed = g.finalShippingFee != null;
    const needed = g.nextTierParticipantsNeeded;

    return (
        <div className={`tier ${compact ? "compact" : ""}`}>
            <p className="tier-title">인원별 1인 배송비</p>
            <ul className="tier-list">
                {tiers.map((t, i) => {
                    const on = i === current;
                    return (
                        <li key={t.minParticipants} className={`tier-row ${on ? "on" : ""}`} aria-current={on ? "true" : undefined}>
                            <span className="tier-range">
                                {tierLabel(t)}
                                {on && <span className="tier-badge">{confirmed ? "최종" : "현재"}</span>}
                            </span>
                            <span className="tier-fee">₩{t.shippingFee.toLocaleString()}</span>
                        </li>
                    );
                })}
            </ul>

            {/* 모집 중: 내가 참여하면 몇 번째인지와 그때 내는 배송비 (강조된 "현재" 구간과 다를 수 있음) */}
            {!confirmed && g.status === "OPEN" && (
                <p className="tier-note">
                    지금 참여하면 {g.participantCount + 1}번째 · 1인 배송비 <strong>₩{g.perPersonShippingFee.toLocaleString()}</strong>
                </p>
            )}
            {confirmed ? (
                <p className="tier-note confirmed">
                    확정 배송비 <strong>₩{g.finalShippingFee!.toLocaleString()}</strong>
                    <span className="tier-sub"> · 최종 {g.participantCount}명 기준, 더 낸 배송비는 차액 환불돼요</span>
                </p>
            ) : needed != null && needed > 0 && g.nextTierShippingFee != null ? (
                <p className="tier-note">
                    <strong>{needed}명</strong> 더 모이면 1인 배송비 <strong>₩{g.nextTierShippingFee.toLocaleString()}</strong>
                </p>
            ) : g.status === "OPEN" ? (
                <p className="tier-note muted">가장 낮은 배송비 구간이에요.</p>
            ) : null}
        </div>
    );
}
