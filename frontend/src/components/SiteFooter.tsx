import { Fragment } from "react";
import { Link } from "react-router-dom";
import { DISCOGS_DISCLAIMER } from "../api/external";

// PC 하단 푸터 (모든 PC 화면 맨 아래)
// ※ 회사 정보는 시연용 예시 값 → 실제 사업자 정보가 정해지면 바꿔야 함
// ※ 약관 화면은 아직 없어서 링크는 "준비 중" 화면으로 감
const policyLinks = [
    { label: "개인정보처리방침", to: "/policy/privacy", strong: true },
    { label: "이용약관", to: "/policy/terms" },
    { label: "결제대행 위탁사", to: "/policy/payment" },
    { label: "분쟁해결기준", to: "/policy/dispute" },
    { label: "청소년 보호정책", to: "/policy/youth" },
];

export default function SiteFooter() {
    return (
        <footer className="site-footer">
            <div className="site-container">
                <p className="site-footer-copy">© 2026 한정판 공동구매 ALL RIGHTS RESERVED</p>
                <p>
                    상호 : 한정판 공동구매 (팀 프로젝트 시연용) | 대표 : 4팀 | 주소 : 예시 주소 | 고객센터 : help@example.com
                </p>
                <p>
                    사업자등록번호 : 000-00-00000 (예시) | 통신판매업신고 : 0000-예시-0000 | 결제 : 토스페이먼츠 (테스트 결제)
                </p>
                <p className="site-footer-note">
                    공동구매 상품은 목표 인원이 모이지 않으면 결제 금액 전액이 환불됩니다. 상품·배송에 관한 자세한 내용은 각 상품 페이지에서 확인해 주세요.
                </p>
                {/* Discogs API 비제휴 고지 (외부 상품 데이터 이용 약관, docs/external-product-guide.md 5장) */}
                <p className="site-footer-note">{DISCOGS_DISCLAIMER}</p>
                <nav className="site-footer-links" aria-label="약관 및 정책">
                    {policyLinks.map((l, i) => (
                        <Fragment key={l.to}>
                            {i > 0 && <span aria-hidden="true">·</span>}
                            <Link to={l.to} className={l.strong ? "strong" : undefined}>
                                {l.label}
                            </Link>
                        </Fragment>
                    ))}
                </nav>
            </div>
        </footer>
    );
}
