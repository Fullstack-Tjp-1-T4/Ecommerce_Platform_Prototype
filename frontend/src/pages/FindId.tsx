import { useState, type FormEvent, type ReactNode } from 'react';
import { Link } from 'react-router-dom';
import { getErrorMessage } from '../api/client';
import { findAccount, type SignupProvider } from '../api/findAccount';
import FindAccountResult from '../components/FindAccountResult';
import PcHeader from '../components/PcHeader';
import { MobileHeader } from '../components/MobileLayout';
import useIsMobile from '../hooks/useIsMobile';
import './shop.css';
import './FindId.css';

const isEmail = (v: string) => /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(v);

// 이메일로 찾기 (로그인 화면의 [이메일로 찾기]에서 옴)
// 등록된 이메일이면 결과 화면(FindAccountResult)으로 바뀜. 백엔드에 API가 아직 없으면 준비 중이라고 안내함
export default function FindId() {
  const isMobile = useIsMobile(); // 메인과 같은 헤더 (PC/모바일)
  const [email, setEmail] = useState('');
  const [error, setError] = useState('');
  const [notice, setNotice] = useState<ReactNode>(null);
  const [submitting, setSubmitting] = useState(false);
  const [found, setFound] = useState<{ email: string; provider: SignupProvider } | null>(null);

  const handleSubmit = async (e: FormEvent<HTMLFormElement>) => {
    e.preventDefault();
    if (submitting) return;
    setError('');
    setNotice(null);

    const value = email.trim();
    if (!value) {
      setError('이메일을 입력해 주세요.');
      return;
    }
    if (!isEmail(value)) {
      setError('올바른 이메일 형식이 아닙니다.');
      return;
    }

    setSubmitting(true);
    try {
      const result = await findAccount(value);
      if (result.status === 'found') {
        setFound({ email: value, provider: result.provider });
      } else if (result.status === 'notFound') {
        setNotice(
          <>
            등록된 이메일이 없어요. 이메일을 다시 확인해 주세요. <Link to="/signup">회원가입하기</Link>
          </>,
        );
      } else {
        setNotice(
          <>
            이메일로 찾기는 아직 준비 중이에요. 가입할 때 쓴 카카오·구글 계정이나 이메일로 로그인해 주세요.{' '}
            <Link to="/login">로그인하러 가기</Link>
          </>,
        );
      }
    } catch (err) {
      setError(getErrorMessage(err));
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <div className="find-id-page shop">
      {isMobile ? <MobileHeader logo /> : <PcHeader showCategory={false} />}
      <main className="login-wrap">
        {found ? (
          <FindAccountResult
            {...found}
            onRetry={() => {
              setFound(null);
              setEmail('');
            }}
          />
        ) : (
          <form className="login-box find-box" onSubmit={handleSubmit} noValidate>
            <h2 className="find-title">이메일로 찾기</h2>
            <p className="find-desc">가입할 때 사용한 이메일을 입력해 주세요.</p>

            <div className="fields">
              <input
                type="email"
                aria-label="이메일"
                placeholder="이메일 입력"
                autoComplete="email"
                value={email}
                onChange={(e) => {
                  setEmail(e.target.value);
                  setError('');
                  setNotice(null);
                }}
              />
            </div>

            {error && (
              <p className="error" role="alert">
                {error}
              </p>
            )}

            {notice && (
              <p className="notice" role="status">
                {notice}
              </p>
            )}

            <div className="find-actions">
              <button type="submit" className="btn btn-next" disabled={submitting}>
                {submitting ? '확인 중' : '다음'}
              </button>
            </div>
          </form>
        )}
      </main>
    </div>
  );
}
