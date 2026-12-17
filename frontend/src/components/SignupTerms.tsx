import './SignupTerms.css';

type Props = {
  agreed: boolean;
  onChange: (agreed: boolean) => void;
};

// 회원가입 화면의 개인정보 수집·이용 동의 칸
// 내용은 public/privacy.html(개인정보처리방침)과 맞춰야 함 → 한쪽을 고치면 다른 쪽도 같이 고치기
export default function SignupTerms({ agreed, onChange }: Props) {
  return (
    <div className="signup-terms">
      <div className="terms-box" role="region" aria-label="개인정보 수집·이용 동의 내용" tabIndex={0}>
        <h3>개인정보 수집·이용 동의</h3>
        <p>회원가입을 위해 아래와 같이 개인정보를 수집·이용합니다.</p>

        <h4>1. 수집 항목</h4>
        <p>카카오·구글 계정의 이메일, 이름(닉네임), 계정 식별값</p>

        <h4>2. 이용 목적</h4>
        <p>회원 식별과 로그인, 주문·결제·배송 처리와 그에 필요한 안내</p>

        <h4>3. 보관 기간</h4>
        <p>
          <strong>회원 탈퇴 시까지</strong> 보관하고, 탈퇴하면 지체 없이 삭제합니다. 다만 관계 법령에 따라
          보관해야 하는 정보는 해당 법령이 정한 기간 동안 보관한 뒤 삭제합니다.
        </p>

        <h4>4. 동의를 거부할 권리</h4>
        <p>동의를 거부할 수 있습니다. 다만 가입에 꼭 필요한 정보라서 동의하지 않으면 회원가입을 할 수 없습니다.</p>
      </div>

      <label className="terms-check">
        <input type="checkbox" checked={agreed} onChange={(e) => onChange(e.target.checked)} />
        <span>[필수] 개인정보 수집·이용에 동의합니다.</span>
      </label>

      <a className="terms-link" href="/privacy.html" target="_blank" rel="noreferrer">
        개인정보처리방침 전체 보기
      </a>
    </div>
  );
}
