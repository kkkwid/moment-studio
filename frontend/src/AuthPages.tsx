import { ArrowLeft, ArrowRight, Check, Film, LockKeyhole, UserRoundPlus } from 'lucide-react'
import { useState } from 'react'
import type { FormEvent, ReactNode } from 'react'
import { Link, useNavigate, useLocation } from 'react-router-dom'
import { changePassword, checkAvailability, errorMessage, signIn, signUp } from './api'
import { ServiceNotice } from './AdminOperations'
import { Brand, Field, Notice, ThemeButton } from './ui'

const minPasswordLength = 8
const passwordHint = `${minPasswordLength}자 이상`

function passwordError(password: string, confirmation: string) {
  if ([...password].length < minPasswordLength) return `비밀번호는 ${minPasswordLength}자 이상이어야 합니다.`
  if (new TextEncoder().encode(password).length > 72) return '비밀번호는 UTF-8 기준 72바이트 이하여야 합니다.'
  if (password !== confirmation) return '비밀번호 확인이 일치하지 않습니다.'
  return ''
}

export function AuthLayout({ children }: { children: ReactNode }) {
  return <div className="auth-layout">
    <div className="auth-panel">
      <header className="auth-header"><Brand /><ThemeButton /></header>
      <ServiceNotice /><main className="auth-main">{children}</main>
      <footer className="auth-footer"><span>© Moment Studio</span><div><Link to="/terms">이용약관</Link><Link to="/privacy">개인정보 처리방침</Link></div></footer>
    </div>
    <aside className="auth-visual">
      <img src="/coast.webp" alt="" />
      <span className="visual-mark"><Film size={20} /> Moment Studio</span>
      <div className="visual-copy">
        <p>사진과 영상으로 만드는 나만의 이야기</p>
        <h2>모든 순간은<br />이야기가 된다<span>.</span></h2>
      </div>
    </aside>
  </div>
}

export function LoginPage() {
  const location = useLocation()
  const announcement = (location.state as { announcement?: string } | null)?.announcement
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const form = new FormData(event.currentTarget)
    setBusy(true)
    setError('')
    try {
      await signIn(String(form.get('loginId')), String(form.get('password')))
    } catch (error) {
      setError(errorMessage(error))
    } finally {
      setBusy(false)
    }
  }

  return <section className="auth-form">
    <div className="eyebrow">CREATOR WORKSPACE</div>
    <h1>로그인</h1>
    <p className="intro">계정으로 로그인하고 스튜디오를 시작하세요.</p>
    <Notice good>{announcement}</Notice>
    <form onSubmit={submit}>
      <Field label="아이디" name="loginId" placeholder="아이디를 입력하세요" autoComplete="username" required maxLength={32} />
      <Field label="비밀번호" name="password" type="password" placeholder="비밀번호를 입력하세요" autoComplete="current-password" required maxLength={72} />
      <Notice>{error}</Notice>
      <button className="button primary full" disabled={busy}>{busy ? '로그인 중…' : <>로그인 <ArrowRight size={17} /></>}</button>
    </form>
    <p className="auth-switch">아직 계정이 없으신가요? <Link to="/signup">회원가입</Link></p>
    <div className="approval-note"><LockKeyhole size={15} /> 신규 계정은 관리자 승인 후 이용할 수 있습니다.</div>
  </section>
}

export function SignupPage() {
  const navigate = useNavigate()
  const [busy, setBusy] = useState(false)
  const [email, setEmail] = useState('')
  const [login, setLogin] = useState('')
  const [check, setCheck] = useState<{ loginId?: string; email?: string }>({})
  const [error, setError] = useState('')
  const [checking, setChecking] = useState<'' | 'loginId' | 'email'>('')

  async function availability(type: 'loginId' | 'email') {
    setChecking(type)
    const value = type === 'email' ? email : login
    try {
      const available = await checkAvailability(type, value)
      setCheck((previous) => ({ ...previous, [type]: (available ? '사용 가능' : '이미 등록됨') + ' · ' + value }))
    } catch (error) {
      setCheck((previous) => ({ ...previous, [type]: errorMessage(error) + ' · ' + value }))
    } finally {
      setChecking('')
    }
  }

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const form = new FormData(event.currentTarget)
    const password = String(form.get('password'))
    const passwordConfirmation = String(form.get('passwordConfirmation'))
    const validation = passwordError(password, passwordConfirmation)
    setError(validation)
    if (validation) return
    setBusy(true)
    try {
      const result = await signUp({ loginId: login, email, name: String(form.get('name')), password, passwordConfirmation,
        termsAccepted: form.has('terms'), privacyAccepted: form.has('privacy') })
      navigate('/login', { replace: true, state: { announcement: result.message } })
    } catch (error) {
      setError(errorMessage(error))
    } finally {
      setBusy(false)
    }
  }

  function duplicate(type: 'loginId' | 'email', value: string) {
    return <button className="check-button" type="button" disabled={!value || !!checking} onClick={() => void availability(type)}>
      {checking === type ? '확인 중…' : '중복 확인'}
    </button>
  }

  const checkLabel = (type: 'loginId' | 'email', value: string) =>
    check[type]?.endsWith(' · ' + value) && <small role="status">{check[type]?.slice(0, -value.length - 3)}</small>

  return <section className="auth-form signup-form">
    <Link className="back-link" to="/login"><ArrowLeft size={15} /> 로그인</Link>
    <h1>회원가입</h1>
    <p className="intro">가입 신청을 작성하면 관리자가 확인합니다.</p>
    <form onSubmit={submit}>
      <Field label="아이디" name="loginId" value={login} onChange={(event) => setLogin(event.target.value)}
        autoComplete="username" placeholder="영문·숫자 3–32자" pattern="[A-Za-z0-9][A-Za-z0-9_.\x2D]{2,31}" required maxLength={32}
        end={duplicate('loginId', login)} />
      {checkLabel('loginId', login)}
      <Field label="이름" name="name" placeholder="이름을 입력하세요" autoComplete="name" required maxLength={80} />
      <Field label="이메일" name="email" type="email" value={email} onChange={(event) => setEmail(event.target.value)}
        autoComplete="email" placeholder="name@example.com" required maxLength={254} end={duplicate('email', email)} />
      {checkLabel('email', email)}
      <Field label="비밀번호" name="password" type="password" placeholder={passwordHint} autoComplete="new-password" required minLength={minPasswordLength} maxLength={72} />
      <Field label="비밀번호 확인" name="passwordConfirmation" type="password" autoComplete="new-password" required minLength={minPasswordLength} maxLength={72} />
      <div className="agreements">
        <label><input type="checkbox" name="terms" required /><span><Link to="/terms" target="_blank" rel="noopener">서비스 이용약관</Link> 동의 (필수)</span></label>
        <label><input type="checkbox" name="privacy" required /><span><Link to="/privacy" target="_blank" rel="noopener">개인정보 수집 및 이용</Link> 동의 (필수)</span></label>
      </div>
      <Notice>{error}</Notice>
      <button className="button primary full" disabled={busy}>{busy ? '신청 중…' : <><UserRoundPlus size={17} /> 가입 신청</>}</button>
    </form>
  </section>
}

export function PasswordPage({ required }: { required: boolean }) {
  const navigate = useNavigate()
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const form = new FormData(event.currentTarget)
    const newPassword = String(form.get('newPassword'))
    const passwordConfirmation = String(form.get('passwordConfirmation'))
    const validation = passwordError(newPassword, passwordConfirmation)
    setError(validation)
    if (validation) return
    setBusy(true)
    setError('')
    try {
      await changePassword({
        currentPassword: String(form.get('currentPassword')), newPassword, passwordConfirmation,
      })
      navigate('/login', { replace: true, state: { announcement: '비밀번호가 변경되었습니다. 새 비밀번호로 로그인해 주세요.' } })
    } catch (error) {
      setError(errorMessage(error))
    } finally {
      setBusy(false)
    }
  }

  return <section className={required ? 'auth-form' : 'panel profile'}>
    <h1>비밀번호 변경</h1>
    <p className="intro">{required ? '스튜디오를 이용하려면 초기 비밀번호를 변경해 주세요.' : '변경하면 모든 기기에서 다시 로그인해야 합니다.'}</p>
    <form onSubmit={submit}>
      <Field label="현재 비밀번호" name="currentPassword" type="password" autoComplete="current-password" required maxLength={72} />
      <Field label="새 비밀번호" name="newPassword" type="password" autoComplete="new-password" placeholder={passwordHint} required minLength={minPasswordLength} maxLength={72} />
      <Field label="새 비밀번호 확인" name="passwordConfirmation" type="password" autoComplete="new-password" required minLength={minPasswordLength} maxLength={72} />
      <Notice>{error}</Notice>
      <button className="button primary full" disabled={busy}>{busy ? '변경 중…' : <><Check size={17} /> 비밀번호 변경</>}</button>
    </form>
  </section>
}

export function LegalPage({ privacy }: { privacy: boolean }) {
  return <section className="auth-form legal">
    <Link className="back-link" to="/signup"><ArrowLeft size={15} /> 회원가입</Link>
    <h1>{privacy ? '개인정보 수집 및 이용' : '서비스 이용약관'}</h1>
    <p className="intro">2026년 12월 3일 버전</p>
    {privacy ? <>
      <h2>수집 항목과 목적</h2><p>아이디, 이름, 이메일, 비밀번호 해시와 동의 이력을 수집하여 가입 신청, 승인, 로그인 및 계정 보호에 사용합니다.</p>
      <h2>보관과 접근</h2><p>계정 정보는 회원 관리 및 보안 기록에 사용하며 관리 권한이 있는 사람만 접근합니다. 내 계정에서 탈퇴하면 아이디·이름·이메일이 제거되고 영상 파일은 정리됩니다. 서비스 운영에 필요한 탈퇴 처리 기록과 동의 이력은 보관합니다.</p>
    </> : <>
      <h2>서비스 이용</h2><p>가입은 관리자 승인을 거쳐야 합니다. 계정의 인증 정보는 본인이 관리해야 하며 관리자 승인이나 다른 회원의 접근 권한을 침해할 수 없습니다.</p>
      <h2>콘텐츠 이용</h2><p>향후 편집 기능을 사용할 때에는 게시와 편집 권한을 보유한 자료만 등록할 수 있습니다.</p>
    </>}
  </section>
}
