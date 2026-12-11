import { useEffect, useState, type FormEvent, type ReactNode } from "react";
import { useNavigate } from "react-router-dom";
import { Eye, EyeOff } from "lucide-react";
import "./mypage-account.css";
import { ApiError, clearTokens, ERROR_CODE, getErrorMessage, getFieldErrors, isAbortError } from "../../api/client";
import {
  changePassword,
  fetchMyInfo,
  NICKNAME_MAX_LENGTH,
  PASSWORD_MESSAGE,
  PASSWORD_PATTERN,
  PHONE_MESSAGE,
  PHONE_PATTERN,
  updateMyInfo,
  withdraw,
  type MemberInfo,
} from "../../api/members";
import { formatDate } from "../../api/reviews";

// 마이페이지 > 계정 설정: 내 정보 조회·수정, 비밀번호 변경, 회원 탈퇴
//   조회 GET /api/members/me · 수정 PATCH /api/members/me · 비밀번호 PATCH /api/members/me/password · 탈퇴 DELETE /api/members/me
// 로그인 문제(401 AUTH_002·003·005)나 회원 없음(404 MEMBER_002)이면 "다시 로그인" 안내로 바꿈
type Props = {
  onProfileChange?: (info: MemberInfo) => void; // 닉네임 등이 바뀌면 마이페이지 프로필 카드에 반영
};

// 로그인을 다시 해야 하는 오류인지 (토큰 문제 또는 탈퇴한 회원)
function needsLogin(e: unknown) {
  return e instanceof ApiError && (e.status === 401 || e.code === ERROR_CODE.MEMBER_NOT_FOUND);
}

export default function AccountSettings({ onProfileChange }: Props) {
  const navigate = useNavigate();
  const [info, setInfo] = useState<MemberInfo | null>(null);
  const [loadError, setLoadError] = useState<unknown>(null);
  const [retry, setRetry] = useState(0);
  const [loginError, setLoginError] = useState<unknown>(null); // 저장 중 로그인 문제가 생긴 경우

  useEffect(() => {
    const controller = new AbortController();
    fetchMyInfo(controller.signal)
      .then((data) => {
        setInfo(data);
        setLoadError(null);
      })
      .catch((e: unknown) => {
        if (!isAbortError(e)) setLoadError(e);
      });
    return () => controller.abort();
  }, [retry]);

  const relogin = loginError ?? (needsLogin(loadError) ? loadError : null);
  if (relogin) {
    return (
      <Panel title="계정 설정">
        <div className="account-center">
          <p className="account-strong">{getErrorMessage(relogin)}</p>
          <button
            type="button"
            className="account-btn primary"
            onClick={() => {
              clearTokens();
              navigate("/login");
            }}
          >
            로그인하러 가기
          </button>
        </div>
      </Panel>
    );
  }
  if (loadError) {
    return (
      <Panel title="계정 설정">
        <div className="account-center">
          <p className="account-strong">내 정보를 불러오지 못했어요</p>
          <p className="account-muted">{getErrorMessage(loadError)}</p>
          <button type="button" className="account-btn" onClick={() => setRetry((n) => n + 1)}>다시 시도</button>
        </div>
      </Panel>
    );
  }
  if (!info) {
    return (
      <Panel title="계정 설정">
        <p className="account-muted">내 정보를 불러오는 중이에요...</p>
      </Panel>
    );
  }

  const onSaved = (next: MemberInfo) => {
    setInfo(next);
    onProfileChange?.(next);
  };

  return (
    <div className="account">
      <ProfileSection info={info} onSaved={onSaved} onLoginError={setLoginError} />
      <PasswordSection onLoginError={setLoginError} />
      <WithdrawSection info={info} onLoginError={setLoginError} />
    </div>
  );
}

function Panel({ title, children }: { title: string; children: ReactNode }) {
  return (
    <section className="account-panel">
      <h2 className="account-title">{title}</h2>
      {children}
    </section>
  );
}

// ---------------- 내 정보 (조회 + 닉네임·전화번호 수정) ----------------
function ProfileSection({
  info,
  onSaved,
  onLoginError,
}: {
  info: MemberInfo;
  onSaved: (info: MemberInfo) => void;
  onLoginError: (e: unknown) => void;
}) {
  const [nickname, setNickname] = useState(info.nickname);
  const [phone, setPhone] = useState(info.phone ?? "");
  const [errors, setErrors] = useState<{ nickname?: string; phone?: string; form?: string }>({});
  const [saving, setSaving] = useState(false);
  const [done, setDone] = useState(false);

  // 바뀐 값만 보냄 (nickname, phone 중)
  const changes: { nickname?: string; phone?: string } = {};
  if (nickname.trim() !== info.nickname) changes.nickname = nickname.trim();
  if (phone.trim() !== (info.phone ?? "")) changes.phone = phone.trim();
  const changed = Object.keys(changes).length > 0;

  const onSubmit = async (e: FormEvent) => {
    e.preventDefault();
    if (!changed || saving) return;
    // 보내기 전에 백엔드와 같은 규칙으로 확인
    const check: typeof errors = {};
    if (changes.nickname !== undefined && (changes.nickname === "" || changes.nickname.length > NICKNAME_MAX_LENGTH)) {
      check.nickname = "닉네임은 1~20자로 입력해 주세요.";
    }
    if (changes.phone !== undefined && !PHONE_PATTERN.test(changes.phone)) check.phone = PHONE_MESSAGE;
    setErrors(check);
    setDone(false);
    if (Object.keys(check).length > 0) return;

    setSaving(true);
    try {
      const updated = await updateMyInfo(changes);
      // 200 → 수정 성공 (data: 수정된 내 정보)
      onSaved(updated ?? { ...info, ...changes });
      setDone(true);
    } catch (err) {
      if (needsLogin(err)) return onLoginError(err);
      if (err instanceof ApiError && err.code === ERROR_CODE.NICKNAME_DUPLICATED) {
        setErrors({ nickname: getErrorMessage(err) }); // 409 MEMBER_003
        return;
      }
      const fields = getFieldErrors(err); // 400 COMMON_001
      if (fields.nickname || fields.phone) setErrors({ nickname: fields.nickname, phone: fields.phone });
      else setErrors({ form: getErrorMessage(err) });
    } finally {
      setSaving(false);
    }
  };

  return (
    <Panel title="내 정보">
      <dl className="account-info">
        <div><dt>이메일</dt><dd>{info.email}</dd></div>
        <div><dt>이름</dt><dd>{info.name}</dd></div>
        <div><dt>회원 유형</dt><dd>{info.role === "ADMIN" ? "관리자" : "일반 회원"}</dd></div>
        <div><dt>가입일</dt><dd>{formatDate(info.createdAt)}</dd></div>
      </dl>

      <form className="account-form" onSubmit={onSubmit} noValidate>
        <Field label="닉네임" htmlFor="account-nickname" error={errors.nickname}>
          <input
            id="account-nickname"
            className="account-input"
            value={nickname}
            maxLength={NICKNAME_MAX_LENGTH}
            onChange={(e) => setNickname(e.target.value)}
          />
        </Field>
        <Field label="휴대폰 번호" htmlFor="account-phone" error={errors.phone}>
          <input
            id="account-phone"
            className="account-input"
            value={phone}
            inputMode="tel"
            placeholder="010-1234-5678"
            onChange={(e) => setPhone(e.target.value)}
          />
        </Field>
        <p className="account-muted">이메일은 바꿀 수 없어요. 바꾼 항목만 저장돼요.</p>
        {errors.form && <p role="alert" className="account-error">{errors.form}</p>}
        {done && <p role="status" className="account-success">내 정보가 수정됐어요.</p>}
        <button type="submit" className="account-btn primary" disabled={!changed || saving}>
          {saving ? "저장 중..." : "저장"}
        </button>
      </form>
    </Panel>
  );
}

// ---------------- 비밀번호 변경 ----------------
// 성공하면 서버가 Refresh Token을 지움 → 토큰을 지우고 다시 로그인하도록 안내
function PasswordSection({ onLoginError }: { onLoginError: (e: unknown) => void }) {
  const navigate = useNavigate();
  const [form, setForm] = useState({ current: "", next: "", confirm: "" });
  const [errors, setErrors] = useState<{ current?: string; next?: string; confirm?: string; form?: string }>({});
  const [saving, setSaving] = useState(false);
  const [done, setDone] = useState(false);

  const set = (key: keyof typeof form) => (value: string) => setForm((f) => ({ ...f, [key]: value }));

  const onSubmit = async (e: FormEvent) => {
    e.preventDefault();
    if (saving) return;
    const check: typeof errors = {};
    if (!form.current) check.current = "현재 비밀번호를 입력해 주세요.";
    if (!PASSWORD_PATTERN.test(form.next)) check.next = PASSWORD_MESSAGE;
    if (form.next !== form.confirm) check.confirm = "새 비밀번호가 서로 달라요.";
    setErrors(check);
    if (Object.keys(check).length > 0) return;

    setSaving(true);
    try {
      await changePassword({ currentPassword: form.current, newPassword: form.next });
      // 200 → 변경 성공: 다른 기기·이 기기 모두 다시 로그인
      clearTokens();
      setDone(true);
    } catch (err) {
      if (needsLogin(err)) return onLoginError(err);
      if (err instanceof ApiError && err.code === ERROR_CODE.PASSWORD_MISMATCH) {
        setErrors({ current: getErrorMessage(err) }); // 400 MEMBER_004
        return;
      }
      const fields = getFieldErrors(err); // 400 COMMON_001
      if (fields.currentPassword || fields.newPassword) setErrors({ current: fields.currentPassword, next: fields.newPassword });
      else setErrors({ form: getErrorMessage(err) });
    } finally {
      setSaving(false);
    }
  };

  if (done) {
    return (
      <Panel title="비밀번호 변경">
        <div className="account-center">
          <p className="account-strong">비밀번호가 바뀌었어요. 다시 로그인해 주세요.</p>
          <p className="account-muted">다른 기기에서도 다시 로그인해야 해요.</p>
          <button type="button" className="account-btn primary" onClick={() => navigate("/login")}>로그인하러 가기</button>
        </div>
      </Panel>
    );
  }

  return (
    <Panel title="비밀번호 변경">
      <form className="account-form" onSubmit={onSubmit} noValidate>
        <Field label="현재 비밀번호" htmlFor="account-current" error={errors.current}>
          <PasswordInput id="account-current" autoComplete="current-password" value={form.current} onChange={set("current")} />
        </Field>
        <Field label="새 비밀번호" htmlFor="account-next" error={errors.next}>
          <PasswordInput id="account-next" autoComplete="new-password" value={form.next} onChange={set("next")} />
        </Field>
        <Field label="새 비밀번호 확인" htmlFor="account-confirm" error={errors.confirm}>
          <PasswordInput id="account-confirm" autoComplete="new-password" value={form.confirm} onChange={set("confirm")} />
        </Field>
        <p className="account-muted">{PASSWORD_MESSAGE} 바꾸면 모든 기기에서 다시 로그인해야 해요.</p>
        {errors.form && <p role="alert" className="account-error">{errors.form}</p>}
        <button type="submit" className="account-btn primary" disabled={saving}>
          {saving ? "변경 중..." : "비밀번호 변경"}
        </button>
      </form>
    </Panel>
  );
}

// ---------------- 회원 탈퇴 ----------------
// 관리자 계정은 탈퇴할 수 없음(MEMBER_005) → 버튼 대신 안내
function WithdrawSection({ info, onLoginError }: { info: MemberInfo; onLoginError: (e: unknown) => void }) {
  const navigate = useNavigate();
  const [open, setOpen] = useState(false);
  const [password, setPassword] = useState("");
  const [error, setError] = useState("");
  const [saving, setSaving] = useState(false);

  const onSubmit = async (e: FormEvent) => {
    e.preventDefault();
    if (saving) return;
    if (!password) return setError("비밀번호를 입력해 주세요.");
    if (!window.confirm("정말 탈퇴할까요? 탈퇴하면 개인정보가 지워지고 되돌릴 수 없어요.")) return;
    setSaving(true);
    setError("");
    try {
      await withdraw(password);
      // 200 → 탈퇴 성공 (서버에서 로그아웃까지 처리됨)
      clearTokens();
      window.alert("탈퇴가 완료됐어요. 그동안 이용해 주셔서 감사해요.");
      navigate("/");
    } catch (err) {
      if (needsLogin(err)) return onLoginError(err);
      const fields = getFieldErrors(err);
      setError(fields.password ?? getErrorMessage(err)); // MEMBER_004 / MEMBER_005 / COMMON_001
    } finally {
      setSaving(false);
    }
  };

  return (
    <section className="account-panel withdraw">
      <button type="button" className="account-withdraw-toggle" aria-expanded={open} onClick={() => setOpen((v) => !v)}>
        회원 탈퇴
      </button>
      {open &&
        (info.role === "ADMIN" ? (
          <p className="account-muted">관리자 계정은 탈퇴할 수 없어요.</p>
        ) : (
          <form className="account-form" onSubmit={onSubmit} noValidate>
            <ul className="account-notice">
              <li>이메일·닉네임 등 개인정보가 지워지고 바로 로그아웃돼요.</li>
              <li>같은 이메일·닉네임으로 다시 가입할 수 있어요.</li>
            </ul>
            <Field label="비밀번호 확인" htmlFor="account-withdraw" error={error}>
              <PasswordInput id="account-withdraw" autoComplete="current-password" value={password} onChange={setPassword} />
            </Field>
            <button type="submit" className="account-btn danger" disabled={saving}>
              {saving ? "탈퇴 중..." : "탈퇴하기"}
            </button>
          </form>
        ))}
    </section>
  );
}

function Field({ label, htmlFor, error, children }: { label: string; htmlFor: string; error?: string; children: ReactNode }) {
  return (
    <div className="account-field">
      <label htmlFor={htmlFor} className="account-label">{label}</label>
      {children}
      {error && <p role="alert" className="account-error">{error}</p>}
    </div>
  );
}

// 비밀번호 칸 + 눈 아이콘(보기/숨기기) — 화면에서만 바뀌고 서버로 가는 값은 같음
function PasswordInput({
  id,
  autoComplete,
  value,
  onChange,
}: {
  id: string;
  autoComplete: string;
  value: string;
  onChange: (value: string) => void;
}) {
  const [show, setShow] = useState(false);
  return (
    <div className="account-password">
      <input
        id={id}
        type={show ? "text" : "password"}
        autoComplete={autoComplete}
        className="account-input"
        value={value}
        onChange={(e) => onChange(e.target.value)}
      />
      <button
        type="button"
        className="account-eye"
        aria-label={show ? "비밀번호 숨기기" : "비밀번호 보기"}
        aria-pressed={show}
        onClick={() => setShow((v) => !v)}
      >
        {show ? <EyeOff size={18} /> : <Eye size={18} />}
      </button>
    </div>
  );
}
