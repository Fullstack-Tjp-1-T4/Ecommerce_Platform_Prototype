const steps = [
{ title:"1. 공동구매 모집", context:"원하는 상품에 참여" },
{ title:"2. 해외 합배송", context:"여러 상품을 한번에" },
{ title:"3. 절감액 계산", context:"개별 비용과 비교" },
{ title:"4. 리뷰·평점", context:"경험으로 증명" },
] 

export default function Step() {
return(
     <div className="flex flex-row gap-3 px-[25px]">
        {steps.map((step) => (
            <div
              key={step.title}
              className="flex-1 flex flex-col gap-1 bg-white border border-[#eeeaff] rounded-xl px-4 py-4"
            >
            <p className="text-[14px] font-bold text-[#6c47ff]">{step.title}</p>
            <p className="text-xs text-gray-500">{step.context}</p>
        </div>
        ))}
        </div>
);
}