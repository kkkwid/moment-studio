import { useState } from 'react'
import { PromptVideos } from './PromptVideos'
import { MediaModerationConsent, useMediaModeration } from './MediaModeration'
import type { FormEvent } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { ArrowLeft, FolderOpen, Link2, Sparkles, Upload } from 'lucide-react'
import { Link, NavLink, Navigate, Outlet, useNavigate, useParams } from 'react-router-dom'
import { api, errorMessage } from './api'
import { bytesText, Pager, VideoResult } from './Projects'
import { dateText, Field, Notice } from './ui'

const studio = '/admin/shorts'
const projectsPath = studio + '/projects'
type Workflow = 'UPLOAD' | 'LINK'
const workflows = {
  UPLOAD: { route: studio + '/upload', label: '파일 업로드 편집' },
  LINK: { route: studio + '/links', label: '영상 링크 하이라이트' },
} as const
const maxClips = 20
const minClipSeconds = 5
const maxClipSeconds = 120
const automaticHighlights = { seconds: null, count: null, visual: true }
const statusText = { QUEUED: '대기 중', RENDERING: '생성 중', COMPLETED: '생성 완료', FAILED: '생성 실패', CANCELLED: '취소됨' }
const aspectText = { PORTRAIT: '세로 9:16', SOCIAL: '세로 4:5', SQUARE: '정사각형 1:1', LANDSCAPE: '가로 16:9' }
const cutSeconds = (value: number) => value / 10

type Project = { id: string; title: string; updatedAt: string }
type Source = { id: string; label: string; bytes: number; durationMs: number; expiresAt: string }
type Cut = { start: number; length: number; caption: string }
type DraftCut = { start: string; length: string; caption: string }
const toDraft = (cut: Cut): DraftCut => ({ start: String(cutSeconds(cut.start)), length: String(cutSeconds(cut.length)), caption: cut.caption })
type Clip = {
  id: string; status: keyof typeof statusText; aspect: keyof typeof aspectText
  durationMs: number; createdAt: string; expiresAt: string | null; errorCode: string | null
}
type Settings = {
  aspect: keyof typeof aspectText; quality: 'HD' | 'FHD'; fit: 'CROP' | 'FIT' | 'BLUR'
}
type LinkSource = { source: Source | null; reference: { platform: string; url: string } | null }
type Detail = LinkSource & { project: Project; clips: Clip[]; workflow: Workflow | null }
const defaultSettings: Settings = { aspect: 'PORTRAIT', quality: 'FHD', fit: 'CROP' }
const isActive = (clip: Clip) => clip.status === 'QUEUED' || clip.status === 'RENDERING'
const available = (clip: Clip) => clip.status === 'COMPLETED' && !!clip.expiresAt && Date.parse(clip.expiresAt) > Date.now()

export function ShortsLayout() {
  return <main className="workspace-main">
    <Link className="back-link" to="/admin"><ArrowLeft size={16} /> 관리자</Link>
    <div className="page-heading"><h1>Shorts Studio</h1></div>
    <nav aria-label="Shorts Studio 작업" className="shorts-tabs">
      <NavLink to={workflows.UPLOAD.route}><Upload size={17} aria-hidden="true" /> 파일 업로드</NavLink>
      <NavLink to={workflows.LINK.route}><Link2 size={17} aria-hidden="true" /> 영상 링크</NavLink>
      <NavLink to={studio + '/prompt'}><Sparkles size={17} aria-hidden="true" /> 프롬프트 생성</NavLink>
    </nav>
    <Outlet />
  </main>
}

export function ShortsPrompt({ accountId }: { accountId: string }) {
  return <section>
    <div className="page-heading"><h2>프롬프트 영상 생성</h2></div>
    <PromptVideos accountId={accountId} />
  </section>
}

export function ShortsProjects({ accountId, workflow }: { accountId: string; workflow: Workflow }) {
  const [page, setPage] = useState(0)
  const client = useQueryClient()
  const navigate = useNavigate()
  const key = ['shorts-projects', accountId, workflow]
  const list = useQuery({
    queryKey: [...key, page],
    queryFn: async () => (await api.get<{ items: Project[]; hasMore: boolean }>(projectsPath, { params: { page, workflow } })).data,
  })
  const create = useMutation({
    mutationFn: async (form: FormData) => (await api.post<Project>(projectsPath, {
      title: form.get('title'), rightsConfirmed: form.has('rights'), workflow,
    })).data,
    onSuccess: (project) => {
      void client.invalidateQueries({ queryKey: key })
      navigate(workflows[workflow].route + '/' + project.id)
    },
  })
  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    create.mutate(new FormData(event.currentTarget))
  }

  return <section>
    <div className="page-heading"><h2>{workflows[workflow].label}</h2></div>
    {workflow === 'LINK' && <p className="intro">연결된 원본이 있는 YouTube 링크나 허용된 영상 파일 주소에서 하이라이트를 만들 수 있습니다.</p>}
    <form className="panel project-section shorts-form" onSubmit={submit}>
      <Field label="숏폼 프로젝트 이름" name="title" maxLength={100} required />
      <label className="shorts-check"><input type="checkbox" name="rights" required />
        원본 동영상을 사용하고 편집할 권리가 있습니다.
      </label>
      <button className="button primary" disabled={create.isPending}>숏폼 프로젝트 만들기</button>
      <Notice>{create.error && errorMessage(create.error)}</Notice>
    </form>
    {list.isPending && <p className="table-state" role="status">프로젝트를 불러오는 중…</p>}
    <Notice>{list.error && errorMessage(list.error)}</Notice>
    {list.data?.items.length === 0 && <p className="table-state">이 페이지에 숏폼 프로젝트가 없습니다.</p>}
    <div className="link-cards">{list.data?.items.map((project) =>
      <Link className="panel link-card" to={workflows[workflow].route + '/' + project.id} key={project.id}>
        <FolderOpen /><div><h2>{project.title}</h2><p>{dateText(project.updatedAt)}</p></div>
      </Link>)}</div>
    <Pager page={page} more={!!list.data?.hasMore} change={setPage} />
  </section>
}

export function ShortsRoute({ accountId, workflow }: { accountId: string; workflow?: Workflow }) {
  const id = useParams().id!
  return <ShortsProject key={id} accountId={accountId} id={id} routeWorkflow={workflow} />
}

function ShortsProject({ accountId, id, routeWorkflow }: { accountId: string; id: string; routeWorkflow?: Workflow }) {
  const path = projectsPath + '/' + id
  const client = useQueryClient()
  const navigate = useNavigate()
  const key = ['shorts-project', accountId, id]
  const moderation = useMediaModeration(accountId)
  const [progress, setProgress] = useState(0)
  const [cuts, setCuts] = useState<DraftCut[]>([])
  const [settings, setSettings] = useState(defaultSettings)
  const [selected, setSelected] = useState<string[]>([])
  const detail = useQuery({
    queryKey: key,
    queryFn: async () => (await api.get<Detail>(path)).data,
    refetchInterval: (query) => query.state.data?.clips.some(isActive) ? 1500 : false,
  })
  const refresh = () => client.invalidateQueries({ queryKey: key })
  const upload = useMutation({
    mutationFn: async (file: File) => {
      setProgress(0)
      await api.post(path + '/source', file, {
        params: { name: file.name, moderationConsent: moderation.consent }, headers: { 'Content-Type': 'application/octet-stream' }, timeout: 300_000,
        onUploadProgress: ({ progress }) => setProgress(Math.round((progress ?? 0) * 100)),
      })
    },
    onSuccess: suggestImportedSource,
  })
  const suggest = useMutation({
    mutationFn: async ({ seconds, count, visual }: { seconds: number | null; count: number | null; visual: boolean }) => {
      const request = { seconds, count }
      if (visual) return (await api.post<{ cuts: Cut[]; mode: 'EVEN' | 'VISUAL' }>(path + '/highlights', request)).data
      return { cuts: (await api.post<Cut[]>(path + '/suggest', request)).data, mode: null }
    },
    onSuccess: (value) => setCuts(value.cuts.map(toDraft)),
  })
  const link = useMutation({
    mutationFn: async (form: FormData) => (await api.post<LinkSource>(path + '/link', {
      url: form.get('url'), rightsConfirmed: form.has('linkRights'), moderationConsent: moderation.consent,
    }, { timeout: 180_000 })).data,
    onSuccess: async (result) => result.source ? suggestImportedSource() : refresh(),
  })
  async function suggestImportedSource() {
    await refresh()
    suggest.mutate(automaticHighlights)
  }
  const render = useMutation({
    mutationFn: async (input: Cut[]) => api.post(path + '/clips', { settings, cuts: input }),
    onSuccess: async () => {
      setCuts([])
      await refresh()
    },
  })
  const edit = useMutation({
    mutationFn: async (clip: string) => (await api.get<{ settings: Settings; cut: Cut }>(path + '/clips/' + clip + '/edit')).data,
    onSuccess: (value) => {
      setSettings(value.settings)
      setCuts([toDraft(value.cut)])
      document.getElementById('shorts-editor')?.focus()
    },
  })
  const retry = useMutation({
    mutationFn: (clip: string) => api.post(path + '/clips/' + clip + '/retry'),
    onSuccess: refresh,
  })
  const archive = useMutation({
    mutationFn: async (clips: string[]) => {
      await api.post(path + '/archive-ticket', { clips })
      const query = new URLSearchParams(clips.map((clip) => ['clips', clip]))
      window.location.assign('/api/v1' + path + '/archive/' + clips[0] + '?' + query)
    },
  })
  const remove = useMutation({
    mutationFn: () => api.delete(path),
    onSuccess: () => {
      void client.invalidateQueries({ queryKey: ['shorts-projects', accountId] })
      navigate(routeWorkflow ? workflows[routeWorkflow].route : studio)
    },
  })
  const workflow = detail.data?.workflow ?? (detail.data?.reference ? 'LINK' : 'UPLOAD')
  const source = detail.data?.source
  const clips = detail.data?.clips ?? []
  const active = clips.some(isActive)
  const busy = upload.isPending || link.isPending || suggest.isPending || render.isPending || edit.isPending || retry.isPending || remove.isPending
  const ready = clips.filter(available)
  const archiveSelection = selected.filter((id) => ready.some((clip) => clip.id === id))
  const duration = source ? Math.floor(source.durationMs / 100) : 0
  function updateCut(index: number, update: Partial<DraftCut>) {
    setCuts((previous) => previous.map((cut, i) => i === index ? { ...cut, ...update } : cut))
  }
  function submitCuts(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    render.mutate(cuts.map((cut) => ({
      caption: cut.caption, start: Math.round(Number(cut.start) * 10), length: Math.round(Number(cut.length) * 10),
    })))
  }

  if (detail.data && routeWorkflow !== workflow) {
    return <Navigate replace to={workflows[workflow].route + '/' + id} />
  }

  return <section>
    <Link className="back-link" to={workflows[workflow].route}><ArrowLeft size={16} /> {workflows[workflow].label}</Link>
    {detail.isPending && <p role="status">프로젝트를 불러오는 중…</p>}
    <Notice>{detail.error && errorMessage(detail.error)}</Notice>
    {detail.data && <>
      <div className="page-heading">
        <h2>{detail.data.project.title}</h2>
        <button className="button outline small" disabled={busy || active}
          onClick={() => { if (window.confirm('프로젝트와 포함된 원본 및 클립을 삭제할까요?')) remove.mutate() }}>프로젝트 삭제</button>
      </div>
      <Notice>{remove.error && errorMessage(remove.error)}</Notice>
      <div className="project-layout">
        <div className="shorts-column">
          <section className="panel project-section shorts-form">
            <h2>{workflow === 'LINK' ? '영상 링크' : '원본 동영상'}</h2>
            {source ? <div>
              <strong>{source.label}</strong>
              <p className="intro">{(source.durationMs / 1000).toFixed(1)}초 · {bytesText(source.bytes)} · {dateText(source.expiresAt)}까지 보관</p>
              {detail.data.reference && <a className="back-link" href={detail.data.reference.url} target="_blank" rel="noreferrer">출처 영상 열기</a>}
            </div> : workflow === 'UPLOAD' ? <form className="shorts-form" onSubmit={(event) => {
              event.preventDefault()
              const file = new FormData(event.currentTarget).get('source')
              if (moderation.canUpload && file instanceof File && file.size) upload.mutate(file)
            }}>
              <p className="intro">MP4, MOV, MKV, WEBM · 최대 256 MiB · 5초~30분</p>
              <Field label="원본 동영상 선택" name="source" type="file" accept=".mp4,.mov,.mkv,.webm" required disabled={busy} />
              <MediaModerationConsent moderation={moderation} busy={upload.isPending} />
              <button className="button primary" disabled={busy || !moderation.canUpload}>원본 업로드</button>
              {upload.isPending && <progress aria-label="원본 업로드 진행률" value={progress} max={100} />}
              <Notice>{upload.error && errorMessage(upload.error)}</Notice>
            </form> : <form className="shorts-form" onSubmit={(event) => {
              event.preventDefault()
              link.mutate(new FormData(event.currentTarget))
            }}>
              <p className="intro">YouTube 링크에 연결된 원본이나 직접 영상 파일 주소에서 하이라이트를 제안합니다. 네이버 TV 링크는 출처로 저장됩니다.</p>
              <Field label="영상 링크" name="url" type="url" maxLength={4000} required disabled={busy} />
              <label className="shorts-check"><input type="checkbox" name="linkRights" required disabled={busy} />
                이 영상을 사용하고 편집할 권리가 있습니다.
              </label>
              <MediaModerationConsent moderation={moderation} busy={link.isPending} />
              <button className="button primary" disabled={busy || !moderation.policy.data}>
                {link.isPending ? '영상 링크 확인 중…' : '링크로 가져오기'}
              </button>
              <Notice>{link.error && errorMessage(link.error)}</Notice>
              {detail.data.reference && <p className="intro" role="status">
                <a href={detail.data.reference.url} target="_blank" rel="noreferrer">
                  {detail.data.reference.platform === 'YOUTUBE' ? 'YouTube 출처 영상' : '네이버 TV 출처 영상'}
                </a> 등록 완료 · {detail.data.reference.platform === 'YOUTUBE'
                  ? '편집하려면 서버에 YouTube 원본 저장소를 연결하거나 직접 영상 주소를 입력하세요.'
                  : '직접 영상 주소 대기 중'}
              </p>}
            </form>}
          </section>
          {source && <section className="panel project-section shorts-form" id="shorts-editor" tabIndex={-1}>
            <h2>클립 편집</h2>
            <form className="shorts-form" onSubmit={(event) => {
              event.preventDefault()
              const form = new FormData(event.currentTarget, (event.nativeEvent as SubmitEvent).submitter)
              suggest.mutate({ seconds: Number(form.get('seconds')) || null, count: Number(form.get('count')) || null, visual: form.has('visual') })
            }}>
              <div className="editor-fields">
                <Field label="제안 클립 길이 (초)" name="seconds" type="number" min={minClipSeconds}
                  max={Math.min(maxClipSeconds, Math.floor(cutSeconds(duration)))} placeholder="자동" />
                <Field label="제안 클립 개수" name="count" type="number" min={1} max={maxClips} placeholder="자동 (최대 5개)" />
              </div>
              <div className="video-actions">
                <button className="button primary" name="visual" value="true" disabled={busy || active}>화면 기반 하이라이트</button>
                <button className="button outline" disabled={busy || active}>균등 구간 제안</button>
              </div>
            </form>
            <Notice>{suggest.error && errorMessage(suggest.error)}</Notice>
            {suggest.data?.mode && <p className="intro" role="status">{suggest.data.mode === 'VISUAL'
              ? `화면이 다른 구간 ${suggest.data.cuts.length}개를 추천했습니다.`
              : '구분되는 화면을 찾지 못해 균등한 구간을 제안했습니다.'}</p>}
            <form className="shorts-form" onSubmit={submitCuts}>
              <div className="editor-fields">
                <label className="field"><span>화면 비율</span><select value={settings.aspect}
                  onChange={(event) => setSettings({ ...settings, aspect: event.target.value as Settings['aspect'] })}>
                  {Object.entries(aspectText).map(([value, label]) => <option key={value} value={value}>{label}</option>)}
                </select></label>
                <label className="field"><span>해상도</span><select value={settings.quality}
                  onChange={(event) => setSettings({ ...settings, quality: event.target.value as Settings['quality'] })}>
                  <option value="HD">HD</option><option value="FHD">Full HD</option>
                </select></label>
                <label className="field"><span>화면 맞춤</span><select value={settings.fit}
                  onChange={(event) => setSettings({ ...settings, fit: event.target.value as Settings['fit'] })}>
                  <option value="CROP">중앙 자르기</option><option value="FIT">전체 화면 유지</option><option value="BLUR">흐린 배경 채우기</option>
                </select></label>
              </div>
              {cuts.map((cut, i) => <fieldset className="shorts-cut" key={i}>
                <legend>클립 {i + 1}</legend>
                <div className="editor-fields">
                  <Field label="시작 (초)" type="number" min={0} max={cutSeconds(duration - Math.round(Number(cut.length) * 10))}
                    step={0.1} required value={cut.start}
                    onChange={(event) => updateCut(i, { start: event.target.value })} />
                  <Field label="길이 (초)" type="number" min={minClipSeconds} max={Math.min(maxClipSeconds, cutSeconds(duration - Math.round(Number(cut.start) * 10)))}
                    step={0.1} required value={cut.length}
                    onChange={(event) => updateCut(i, { length: event.target.value })} />
                </div>
                <Field label="자막 (선택)" maxLength={200} value={cut.caption}
                  onChange={(event) => updateCut(i, { caption: event.target.value })} />
                <button className="button outline small" type="button" disabled={busy}
                  onClick={() => setCuts((previous) => previous.filter((_, index) => index !== i))}>구간 제거</button>
              </fieldset>)}
              <div className="video-actions">
                <button className="button outline" type="button" disabled={busy || active || cuts.length >= maxClips}
                  onClick={() => setCuts((previous) => [...previous, { start: '0', length: String(Math.min(15, cutSeconds(duration))), caption: '' }])}>구간 추가</button>
                <button className="button primary" disabled={busy || active || !cuts.length}>클립 생성</button>
              </div>
            </form>
            <Notice>{(render.error || edit.error) && errorMessage(render.error || edit.error)}</Notice>
          </section>}
        </div>
        <section className="panel project-section">
          <h2>생성한 클립</h2>
          {!clips.length && <p className="intro">생성한 클립이 없습니다.</p>}
          {ready.length > 0 && <div className="video-actions">
            <button className="button outline small" disabled={archive.isPending}
              onClick={() => setSelected(ready.slice(0, maxClips).map((clip) => clip.id))}>최근 {Math.min(maxClips, ready.length)}개 선택</button>
            <button className="button outline small" disabled={archive.isPending || !archiveSelection.length}
              onClick={() => archive.mutate(archiveSelection)}>선택한 클립 ZIP 다운로드 ({archiveSelection.length})</button>
          </div>}
          <Notice>{(archive.error || retry.error) && errorMessage(archive.error || retry.error)}</Notice>
          <ul className="job-list">{clips.map((clip) => <li key={clip.id}>
            <strong>{statusText[clip.status]}</strong>
            <small>{clip.durationMs / 1000}초 · {aspectText[clip.aspect]} · {dateText(clip.createdAt)}</small>
            {clip.errorCode && <small>오류 코드 {clip.errorCode}</small>}
            {available(clip) && clip.expiresAt && <>
              <label className="shorts-check"><input type="checkbox" checked={archiveSelection.includes(clip.id)}
                disabled={archive.isPending || (archiveSelection.length >= maxClips && !archiveSelection.includes(clip.id))}
                onChange={(event) => setSelected(event.target.checked ? [...archiveSelection, clip.id] :
                  archiveSelection.filter((id) => id !== clip.id))} /> ZIP에 포함</label>
              <VideoResult id={clip.id} expires={clip.expiresAt} />
            </>}
            {clip.status === 'COMPLETED' && !available(clip) && <p className="intro">보관 기간이 끝났습니다.</p>}
            {source && !isActive(clip) && <div className="video-actions">
              <button className="button outline small" disabled={busy || active}
                onClick={() => edit.mutate(clip.id)}>개별 수정</button>
              {(clip.status === 'FAILED' || clip.status === 'CANCELLED') &&
                <button className="button outline small" disabled={busy || active}
                  onClick={() => retry.mutate(clip.id)}>다시 생성</button>}
            </div>}
          </li>)}</ul>
        </section>
      </div>
    </>}
  </section>
}
