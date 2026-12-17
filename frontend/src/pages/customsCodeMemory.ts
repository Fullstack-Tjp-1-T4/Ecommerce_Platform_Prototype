// 개인통관고유부호: 주문 화면(/checkout) → 주문 요약(/order-summary) 전달용
// 개인정보라 메모리에만 둠. localStorage·sessionStorage·화면 이동 state(방문 기록에 남음)에는 넣지 않음
// 새로고침하거나 결제창으로 넘어가면 사라짐
let customsCode = '';

// 필수 입력인지 (기본: 선택). 서버를 필수로 바꿀 때(backend CUSTOMS_CODE_REQUIRED=true) 같이 켬
// 로컬: frontend/.env.local 에 VITE_CUSTOMS_CODE_REQUIRED=true / 배포: GitHub 저장소 Variables에 같은 이름으로 추가 후 다시 배포
export const CUSTOMS_CODE_REQUIRED =
  ((import.meta.env.VITE_CUSTOMS_CODE_REQUIRED as string | undefined) ?? '').trim() === 'true';

// 앞뒤 공백 제거, 소문자 p → 대문자 (백엔드와 같은 규칙)
export const normalizeCustomsCode = (value: string) => value.trim().toUpperCase();

// P + 숫자 12자리
export const isValidCustomsCode = (value: string) => /^P\d{12}$/.test(value);

export function keepCustomsCode(value: string) {
  customsCode = value;
}

export function getCustomsCode() {
  return customsCode;
}
