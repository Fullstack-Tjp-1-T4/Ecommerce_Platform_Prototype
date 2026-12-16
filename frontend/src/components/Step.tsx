// 메인 "공동구매는 이렇게 진행돼요": 순서가 의미 있는 4단계라 번호를 붙임
const steps = [
    { title: "공동구매 모집", context: "원하는 상품에 참여하고 목표 인원을 함께 채워요." },
    { title: "해외 합배송", context: "모인 주문을 한 번에 들여와 배송비를 나눠요." },
    { title: "절감액 계산", context: "개별 구매했을 때와 비교한 금액을 바로 보여줘요." },
    { title: "리뷰·평점", context: "받아 본 사람들의 후기로 다음 구매를 고르세요." },
];

export default function Step() {
    return (
        <ol className="home-steps">
            {steps.map((step, i) => (
                <li key={step.title} className="home-step">
                    <span className="home-step-no">{i + 1}</span>
                    <p className="home-step-title">{step.title}</p>
                    <p className="home-step-desc">{step.context}</p>
                </li>
            ))}
        </ol>
    );
}
