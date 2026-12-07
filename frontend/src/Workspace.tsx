import { Aperture, ArrowDownRight, ArrowLeft, ArrowRight, CircleCheck, Clock3, LayoutGrid, LogOut, Settings, ShieldCheck, UserRound, UsersRound } from 'lucide-react'
import { useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { Link, NavLink, Navigate, Route, Routes } from 'react-router-dom'
import { api, errorMessage, signOut } from './api'
import type { Account } from './api'
import { PasswordPage } from './AuthPages'
import { ProjectRoute, ProjectsPage } from './Projects'
import { EditorRoute } from './Editor'
import { AccountVideoPolicy, AdminVideoPolicy } from './VideoPolicy'
import { ShortsLayout, ShortsProjects, ShortsPrompt, ShortsRoute } from './Shorts'
import { WithdrawPage } from './WithdrawPage'
import { AuditPage, ServiceNotice, ServiceSettingsPage, VideoOverview } from './AdminOperations'
import { AdminJobs } from './AdminJobs'
import { MediaReviewPage } from './MediaReviewPage'
import { MembersPage } from './MembersPage'
import { Brand, dateText, Notice, StatusPill, ThemeButton } from './ui'

export function Workspace({ account }: { account: Account }) {
  const administrator = account.roles.includes('ROLE_ADMIN')
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)
  async function logout() {
    setBusy(true)
    setError('')
    try {
      await signOut()
    } catch (error) {
      setError(errorMessage(error))
    } finally {
      setBusy(false)
    }
  }

  return <div className="workspace">
    <header className="workspace-header">
      <Brand />
      <nav aria-label="스튜디오">
        <NavLink to="/" end><LayoutGrid size={17} /> 스튜디오</NavLink>
        <NavLink to="/projects"><Aperture size={17} /> 프로젝트</NavLink>
        {administrator && <NavLink to="/admin"><ShieldCheck size={17} /> 관리자</NavLink>}
        <NavLink to="/account"><UserRound size={17} /> 내 계정</NavLink>
      </nav>
      <div className="workspace-tools"><ThemeButton /><button className="icon-button" onClick={() => void logout()}
        disabled={busy} title="로그아웃" aria-label="로그아웃"><LogOut size={18} /></button></div>
    </header>
    <Notice>{error}</Notice>
    <ServiceNotice />
    <Routes>
      <Route path="/" element={<main className="workspace-main">
        <section className="workspace-cover">
          <img src="/coast.webp" alt="" />
          <div><h1>{account.name}님, 반갑습니다.</h1><p>Moment Studio에 오신 것을 환영합니다.</p></div>
        </section>
        <div className="link-cards">
          <Link className="panel link-card" to="/projects"><Aperture /><div><h2>내 프로젝트</h2><p>사진과 동영상을 편집해 MP4를 만드세요.</p></div><ArrowDownRight size={19} /></Link>
          <Link className="panel link-card" to="/account"><UserRound /><div><h2>내 계정</h2><p>승인 상태와 계정 보안을 확인하세요.</p></div><ArrowDownRight size={19} /></Link>
          {administrator && <Link className="panel link-card" to="/admin"><ShieldCheck /><div><h2>관리자 대시보드</h2><p>가입 요청과 회원 상태를 관리하세요.</p></div><ArrowDownRight size={19} /></Link>}
        </div>
      </main>} />
      <Route path="/projects" element={<ProjectsPage accountId={account.id} />} />
      <Route path="/projects/:id/edit" element={<EditorRoute accountId={account.id} />} />
      <Route path="/projects/:id" element={<ProjectRoute accountId={account.id} />} />
      <Route path="/account" element={<main className="workspace-main narrow">
        <div className="page-heading"><h1>내 계정</h1><StatusPill status={account.status} /></div>
        <section className="panel profile">
          <div className="profile-mark"><UserRound size={25} /></div>
          <h2>{account.name}</h2>
          <dl><div><dt>아이디</dt><dd>{account.loginId}</dd></div><div><dt>이메일</dt><dd>{account.email}</dd></div>
            <div><dt>권한</dt><dd>{administrator ? '관리자' : '일반 회원'}</dd></div>
            <div><dt>가입일</dt><dd>{dateText(account.createdAt)}</dd></div></dl>
          <Link className="button outline" to="/account/password"><Settings size={16} /> 비밀번호 변경</Link>
        </section>
        <AccountVideoPolicy accountId={account.id} />
        <Link className="back-link" to="/account/withdraw">회원 탈퇴</Link>
      </main>} />
      <Route path="/account/withdraw" element={<WithdrawPage />} />
      <Route path="/account/password" element={<main className="workspace-main narrow"><Link className="back-link" to="/account"><ArrowLeft size={16} /> 내 계정</Link><PasswordPage required={false} /></main>} />
      {administrator && <>
        <Route path="/admin" element={<AdminDashboard accountId={account.id} />} />
        <Route path="/admin/policies/video" element={<AdminVideoPolicy accountId={account.id} />} />
        <Route path="/admin/quotas/:id" element={<AdminVideoPolicy accountId={account.id} />} />
        <Route path="/admin/service-settings" element={<ServiceSettingsPage accountId={account.id} />} />
        <Route path="/admin/audit" element={<AuditPage accountId={account.id} />} />
        <Route path="/admin/media-reviews" element={<MediaReviewPage accountId={account.id} />} />
        <Route path="/admin/video-jobs" element={<AdminJobs accountId={account.id} />} />
        <Route path="/admin/shorts" element={<Navigate to="/admin/shorts/upload" replace />} />
        <Route path="/admin/shorts" element={<ShortsLayout />}>
          <Route path="upload" element={<ShortsProjects key="upload" accountId={account.id} workflow="UPLOAD" />} />
          <Route path="links" element={<ShortsProjects key="links" accountId={account.id} workflow="LINK" />} />
          <Route path="prompt" element={<ShortsPrompt accountId={account.id} />} />
          <Route path="upload/:id" element={<ShortsRoute accountId={account.id} workflow="UPLOAD" />} />
          <Route path="links/:id" element={<ShortsRoute accountId={account.id} workflow="LINK" />} />
          <Route path=":id" element={<ShortsRoute accountId={account.id} />} />
        </Route>
        <Route path="/admin/members" element={<MembersPage accountId={account.id} />} />
      </>}
      <Route path="*" element={<Navigate to="/" replace />} />
    </Routes>
  </div>
}

function AdminDashboard({ accountId }: { accountId: string }) {
  const summary = useQuery({ queryKey: ['admin-summary', accountId],
    queryFn: async () => (await api.get<Record<'total' | 'pending' | 'approved' | 'suspended', number>>('/admin/dashboard')).data })
  const counters = [
    { key: 'total', label: '전체 회원', icon: UsersRound, status: '' },
    { key: 'pending', label: '승인 대기', icon: Clock3, status: 'PENDING' },
    { key: 'approved', label: '승인 완료', icon: CircleCheck, status: 'APPROVED' },
    { key: 'suspended', label: '이용 정지', icon: Aperture, status: 'SUSPENDED' },
  ] as const
  return <main className="workspace-main">
    <div className="page-heading"><div><p className="eyebrow">MANAGEMENT</p><h1>관리자 대시보드</h1></div>
      <div className="video-actions">
        <Link className="button outline" to="/admin/service-settings">서비스 설정</Link>
        <Link className="button outline" to="/admin/media-reviews">콘텐츠 재검토</Link>
        <Link className="button outline" to="/admin/audit">감사 기록</Link>
        <Link className="button outline" to="/admin/video-jobs">영상 작업 관리</Link>
        <Link className="button outline" to="/admin/shorts/upload">Shorts Studio</Link>
        <Link className="button outline" to="/admin/policies/video">영상 이용 정책</Link>
        <Link className="button primary" to="/admin/members">회원 관리 <ArrowRight size={17} /></Link>
      </div></div>
    {summary.isPending && <p role="status">회원 현황을 불러오는 중…</p>}
    {summary.error && <Notice>{errorMessage(summary.error)}</Notice>}
    {summary.data && <div className="stats">{counters.map(({ key, label, icon: Icon, status }) =>
      <Link className="panel stat" key={key} to={status ? '/admin/members?status=' + status : '/admin/members'}>
        <Icon size={21} aria-hidden="true" /><p>{label}</p><strong>{summary.data[key].toLocaleString('ko-KR')}</strong>
      </Link>)}</div>}
    <VideoOverview accountId={accountId} />
  </main>
}
