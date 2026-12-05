import { useState } from 'react'
import type { FormEvent } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { ArrowLeft } from 'lucide-react'
import { Link } from 'react-router-dom'
import { api, errorMessage } from './api'
import { bytesText, Pager } from './Projects'
import { dateText, Field, Notice } from './ui'

type Settings = {
  registrationOpen: boolean; videoPaused: boolean; retentionHours: number | null; monthlyAiBudgetKrw: number; notice: string
}
type View = {
  settings: Settings; defaultRetentionHours: number
  monthlyAiUsage: { requests: number; reservedKrw: number; inputTokens: number; outputTokens: number }
}
type Availability = Pick<Settings, 'registrationOpen' | 'videoPaused' | 'notice'>
const statusKey = ['service-status']
const endpoint = '/admin/service-settings'

export function ServiceNotice() {
  const status = useQuery({
    queryKey: statusKey,
    queryFn: async () => (await api.get<Availability>('/service-status')).data,
    refetchInterval: 60_000,
  })
  const service = status.data
  if (!service || (!service.notice && !service.videoPaused && service.registrationOpen)) return null
  return <aside className="panel service-notice" aria-label="서비스 공지">
    {service.notice && <p>{service.notice}</p>}
    {service.videoPaused && <p>영상 점검 중으로 새 업로드와 생성을 잠시 중지했습니다.</p>}
    {!service.registrationOpen && <p>현재 신규 회원가입을 받지 않습니다.</p>}
  </aside>
}

export function ServiceSettingsPage({ accountId }: { accountId: string }) {
  const client = useQueryClient()
  const key = ['admin-service-settings', accountId]
  const settings = useQuery({ queryKey: key, queryFn: async () => (await api.get<View>(endpoint)).data })
  const save = useMutation({
    mutationFn: async (value: Settings) => (await api.put<View>(endpoint, value)).data,
    onSuccess: (value) => {
      client.setQueryData(key, value)
      void client.invalidateQueries({ queryKey: statusKey })
    },
  })
  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const fields = new FormData(event.currentTarget)
    const retention = String(fields.get('retention'))
    save.mutate({
      registrationOpen: fields.has('registration'), videoPaused: fields.has('paused'),
      retentionHours: retention === '' ? null : Number(retention),
      monthlyAiBudgetKrw: Number(fields.get('budget')), notice: String(fields.get('notice')),
    })
  }

  const view = settings.data
  return <main className="workspace-main narrow">
    <Link className="back-link" to="/admin"><ArrowLeft size={16} /> 관리자</Link>
    <div className="page-heading"><h1>서비스 설정</h1></div>
    {settings.isPending && <p role="status">설정을 불러오는 중…</p>}
    <Notice>{(settings.error || save.error) && errorMessage(settings.error || save.error)}</Notice>
    {save.isSuccess && <Notice good>서비스 설정을 저장했습니다.</Notice>}
    {view && <form key={settings.dataUpdatedAt} className="panel project-section shorts-form" onSubmit={submit}>
      <label className="shorts-check"><input type="checkbox" name="registration" defaultChecked={view.settings.registrationOpen} />
        신규 회원가입 허용</label>
      <label className="shorts-check"><input type="checkbox" name="paused" defaultChecked={view.settings.videoPaused} />
        영상 점검 모드</label>
      <p className="intro">점검 중에는 새 원본 업로드와 영상 생성 요청이 중지됩니다. 기존 미리보기와 다운로드는 이용할 수 있습니다.</p>
      <Field label="새 파일 보관 시간" name="retention" type="number" min={1} max={168} step={1}
        placeholder={'기본 ' + view.defaultRetentionHours + '시간'} defaultValue={view.settings.retentionHours ?? ''} />
      <Field label="월 AI 예산 (원)" type="number" name="budget" min={0} max={10_000_000} step={1} required
        defaultValue={view.settings.monthlyAiBudgetKrw} />
      <p className="intro">이번 달 AI 요청 {view.monthlyAiUsage.requests.toLocaleString('ko-KR')}건 · 예산 예약 {view.monthlyAiUsage.reservedKrw.toLocaleString('ko-KR')}원
        <br />확인된 토큰 사용량 · 입력 {view.monthlyAiUsage.inputTokens.toLocaleString('ko-KR')} · 출력 {view.monthlyAiUsage.outputTokens.toLocaleString('ko-KR')}</p>
      <label className="field"><span>서비스 공지</span><textarea name="notice" rows={4} maxLength={500}
        defaultValue={view.settings.notice} /></label>
      <button className="button primary" disabled={save.isPending}>서비스 설정 저장</button>
    </form>}
  </main>
}

type AuditEvent = { id: number; source: string; actorId: string; userId: string; action: string; details: string; createdAt: string }
const actions: Record<string, string> = {
  ACCOUNT_STATUS_CHANGED: '회원 상태 변경', ROLE_CHANGED: '권한 변경', ACCOUNT_WITHDRAWN: '회원 탈퇴',
  VIDEO_JOB_CANCELLED: '영상 작업 취소', VIDEO_JOB_RETRIED: '영상 작업 재시도',
  SERVICE_SETTINGS_CHANGED: '서비스 설정 변경', VIDEO_POLICY_CHANGED: '기본 영상 정책 변경',
  MEMBER_VIDEO_POLICY_CHANGED: '회원별 영상 정책 변경',
}

export function AuditPage({ accountId }: { accountId: string }) {
  const [page, setPage] = useState(0)
  const events = useQuery({
    queryKey: ['admin-audit', accountId, page],
    queryFn: async () => (await api.get<{ items: AuditEvent[]; hasMore: boolean }>('/admin/audit', { params: { page } })).data,
  })
  return <main className="workspace-main">
    <Link className="back-link" to="/admin"><ArrowLeft size={16} /> 관리자</Link>
    <div className="page-heading"><h1>감사 기록</h1></div>
    <Notice>{events.error && errorMessage(events.error)}</Notice>
    {events.isPending && <p className="table-state" role="status">감사 기록을 불러오는 중…</p>}
    {events.data?.items.length === 0 && <p className="table-state">이 페이지에 감사 기록이 없습니다.</p>}
    {!!events.data?.items.length && <section className="panel project-section">
      <div className="table-scroll"><table>
        <thead><tr><th scope="col">시각</th><th scope="col">조치</th><th scope="col">실행 계정</th>
          <th scope="col">대상 계정</th><th scope="col">상세</th></tr></thead>
        <tbody>{events.data.items.map((event) => <tr key={event.source + event.id}>
          <td>{dateText(event.createdAt)}</td><td>{actions[event.action] ?? event.action}</td>
          <td>{event.actorId}</td><td>{event.userId}</td><td>{event.details || '—'}</td>
        </tr>)}</tbody>
      </table></div>
      <Pager page={page} more={events.data.hasMore} change={setPage} />
    </section>}
  </main>
}

type Overview = {
  jobs: { today: number; month: number; videos: number; shorts: number; queued: number; rendering: number; failed: number }
  storage: { sourceBytes: number; outputBytes: number; pendingCleanupBytes: number; totalBytes: number | null; usableBytes: number | null }
}
const sizeText = (bytes: number | null) => bytes == null ? '—' : bytes >= 1_073_741_824 ?
  (bytes / 1_073_741_824).toFixed(1) + ' GiB' : bytesText(bytes)

export function VideoOverview({ accountId }: { accountId: string }) {
  const overview = useQuery({
    queryKey: ['admin-video-overview', accountId],
    queryFn: async () => (await api.get<Overview>('/admin/video-overview')).data,
    refetchInterval: 30_000,
  })
  const data = overview.data
  if (!data) return <Notice>{overview.error && errorMessage(overview.error)}</Notice>
  return <div className="project-layout admin-overview">
    <section className="panel project-section">
      <h2>영상 작업 현황</h2>
      <dl className="policy-list">
        <div><dt>오늘 생성 완료</dt><dd>{data.jobs.today}개</dd></div>
        <div><dt>이번 달 생성 완료</dt><dd>{data.jobs.month}개</dd></div>
        <div><dt>누적 완료</dt><dd>일반 영상 {data.jobs.videos}개 · 숏폼 {data.jobs.shorts}개</dd></div>
        <div><dt>현재 작업</dt><dd>대기 {data.jobs.queued}개 · 생성 중 {data.jobs.rendering}개</dd></div>
        <div><dt>누적 실패</dt><dd>{data.jobs.failed}개</dd></div>
      </dl>
    </section>
    <section className="panel project-section">
      <h2>영상 저장 공간</h2>
      <dl className="policy-list">
        <div><dt>원본 파일</dt><dd>{sizeText(data.storage.sourceBytes)}</dd></div>
        <div><dt>생성 파일</dt><dd>{sizeText(data.storage.outputBytes)}</dd></div>
        <div><dt>자동 정리 대상</dt><dd>{sizeText(data.storage.pendingCleanupBytes)}</dd></div>
        <div><dt>저장 볼륨 가용 / 전체</dt><dd>{sizeText(data.storage.usableBytes)} / {sizeText(data.storage.totalBytes)}</dd></div>
      </dl>
    </section>
  </div>
}
