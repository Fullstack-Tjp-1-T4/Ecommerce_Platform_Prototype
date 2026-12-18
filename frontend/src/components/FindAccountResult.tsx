import { Link } from "react-router-dom";
import type { SignupProvider } from "../api/findAccount";

// 이메일로 찾기 결과: 등록된 이메일이 있을 때 입력 화면(FindId) 대신 보여줌 (스타일은 FindId.css)
const guides: Record<SignupProvider, { method: string; guide: string }> = {
  LOCAL: { method: "이메일", guide: "이메일과 비밀번호로 로그인해 주세요." },
  KAKAO: { method: "카카오", guide: "로그인 화면에서 [카카오로 로그인]을 눌러 주세요." },
  GOOGLE: { method: "구글", guide: "로그인 화면에서 [구글로 로그인]을 눌러 주세요." },
};

type Props = { email: string; provider: SignupProvider; onRetry: () => void };

export default function FindAccountResult({ email, provider, onRetry }: Props) {
  const { method, guide } = guides[provider];
  return (
    <section className="login-box find-box" role="status">
      <h2 className="find-title">정보를 찾았어요</h2>
      <p className="find-desc">입력하신 이메일로 가입한 계정이 있어요.</p>

      <dl className="found-info">
        <div>
          <dt>이메일</dt>
          <dd>{email}</dd>
        </div>
        <div>
          <dt>가입 방법</dt>
          <dd>{method}</dd>
        </div>
      </dl>
      <p className="notice">{guide}</p>

      <div className="find-actions found-actions">
        <button type="button" className="found-retry" onClick={onRetry}>
          다른 이메일로 찾기
        </button>
        <Link to="/login" className="btn btn-next">
          로그인
        </Link>
      </div>
    </section>
  );
}
