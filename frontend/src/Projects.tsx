import { useEffect, useEffectEvent, useRef, useState } from 'react'
import { MediaModerationConsent, useMediaModeration } from './MediaModeration'
import type { FormEvent } from 'react'
import { Link, useNavigate, useParams } from 'react-router-dom'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { ArrowLeft, Download, Film, FolderOpen, ImagePlus, Play, Plus, Trash2 } from 'lucide-react'
import { api, errorMessage } from './api'
import { dateText, Field, Notice } from './ui'
import { useVideoPolicy } from './VideoPolicy'

type Project = { id: string; title: string; updatedAt: string }
type Page<T> = { items: T[]; hasMore: boolean }
type Photo = { id: string; label: string; bytes: number; format: string; durationMs: number | null; expiresAt: string }
type Photos = Page<Photo> & { usage: { count: number; bytes: number; videoCount: number } }
type Aspect = 'LANDSCAPE' | 'PORTRAIT' | 'SQUARE' | 'SOCIAL'
type Job = {
  id: string; durationMs: number; aspect: Aspect; status: 'QUEUED' | 'RENDERING' | 'COMPLETED' | 'FAILED' | 'CANCELLED'
  processedPhotos: number; totalPhotos: number; expiresAt: string | null; errorCode: string | null; createdAt: string
}
type Upload = { file: File; status: '대기' | '업로드 중' | '완료' | '실패' | '취소'; sent: number; error?: string }

const aspects: Record<Aspect, string> = { LANDSCAPE: '가로 16:9', PORTRAIT: '세로 9:16', SQUARE: '정사각형 1:1', SOCIAL: '세로 4:5' }
const jobStatus = { QUEUED: '대기 중', RENDERING: '생성 중', COMPLETED: '생성 완료', FAILED: '생성 실패', CANCELLED: '취소됨' }
const failures: Record<string, string> = { FFMPEG_FAILED: '사진을 MP4로 변환하지 못했습니다.',
  RENDER_TIMEOUT: '영상 생성 제한 시간을 넘었습니다.', STORAGE_UNAVAILABLE: '서버 저장 공간이 부족합니다.',
  ACCOUNT_STORAGE_LIMIT: '계정 저장 공간이 부족합니다.', PHOTO_UNAVAILABLE: '원본 사진을 찾을 수 없습니다.',
  SOURCE_UNAVAILABLE: '원본이 만료됐거나 삭제되었습니다.', CAPTION_FONT_UNAVAILABLE: '자막 글꼴을 사용할 수 없습니다.',
  WORKER_RESTARTED: '서버가 재시작되었습니다. 사진을 확인한 후 다시 시작하세요.' }
export const bytesText = (value: number) => value >= 1_000_000 ? `${(value / 1_000_000).toFixed(1)} MB` : `${Math.ceil(value / 1000)} KB`

export function ProjectsPage({ accountId }: { accountId: string }) {
  const client = useQueryClient()
  const navigate = useNavigate()
  const [page, setPage] = useState(0)
  const list = useQuery({ queryKey: ['projects', accountId, page], queryFn: async () =>
    (await api.get<Page<Project>>('/projects', { params: { page } })).data })
  const create = useMutation({
    mutationFn: async (title: string) => (await api.post<Project>('/projects', { title })).data,
    onSuccess: (project) => {
      void client.invalidateQueries({ queryKey: ['projects', accountId] })
      navigate('/projects/' + project.id)
    },
  })
  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    create.mutate(String(new FormData(event.currentTarget).get('title')))
  }
  return <main className="workspace-main">
    <div className="page-heading"><div><h1>내 프로젝트</h1><p className="intro">사진과 동영상으로 MP4 영상을 만드세요.</p></div></div>
    <form className="panel project-create" onSubmit={submit}>
      <Field label="새 프로젝트 이름" name="title" maxLength={100} required placeholder="예: 제주 여행" />
      <button className="button primary" disabled={create.isPending}><Plus size={17} /> 프로젝트 만들기</button>
    </form>
    <Notice>{create.error && errorMessage(create.error)}</Notice>
    {list.isPending && <p className="table-state" role="status">프로젝트를 불러오는 중…</p>}
    <Notice>{list.error && errorMessage(list.error)}</Notice>
    {list.data?.items.length === 0 && <p className="table-state">이 페이지에 프로젝트가 없습니다.</p>}
    <div className="link-cards">{list.data?.items.map((project) =>
      <Link className="panel link-card" to={'/projects/' + project.id} key={project.id}><FolderOpen />
        <div><h2>{project.title}</h2><p>{dateText(project.updatedAt)}</p></div></Link>)}</div>
    <Pager page={page} more={!!list.data?.hasMore} change={setPage} />
  </main>
}

export function ProjectRoute({ accountId }: { accountId: string }) {
  const id = useParams().id!
  return <ProjectPage key={id} id={id} accountId={accountId} />
}

function ProjectPage({ accountId, id }: { accountId: string; id: string }) {
  const path = '/projects/' + id
  const client = useQueryClient()
  const navigate = useNavigate()
  const [photoPage, setPhotoPage] = useState(0)
  const [upload, setUpload] = useState<Upload[]>([])
  const [uploading, setUploading] = useState(false)
  const [pasteError, setPasteError] = useState('')
  const abort = useRef<AbortController | null>(null)
  const policy = useVideoPolicy(accountId)
  const moderation = useMediaModeration(accountId)
  const project = useQuery({ queryKey: ['project', accountId, id], queryFn: async () => (await api.get<Project>(path)).data })
  const photos = useQuery({ queryKey: ['photos', accountId, id, photoPage], enabled: project.isSuccess,
    queryFn: async () => (await api.get<Photos>(path + '/media', { params: { page: photoPage } })).data })
  const estimate = useQuery({
    queryKey: ['render-estimate', accountId, id],
    enabled: !!photos.data?.usage.count,
    queryFn: async () => (await api.get<{ durationMs: number; capped: boolean }>(path + '/render-estimate')).data,
  })
  const jobs = useQuery({ queryKey: ['jobs', accountId, id], enabled: project.isSuccess,
    queryFn: async () => (await api.get<Job[]>(path + '/jobs')).data,
    refetchInterval: (query) => query.state.data?.some((job) => job.status === 'QUEUED' || job.status === 'RENDERING') ? 1500 : false })
  const active = jobs.data?.some((job) => job.status === 'QUEUED' || job.status === 'RENDERING')
  const invalidate = () => {
    for (const key of ['project', 'photos', 'jobs', 'usage', 'edit-plan', 'render-estimate']) void client.invalidateQueries({ queryKey: [key, accountId] })
  }
  const actions = useMutation({ mutationFn: async (request: () => Promise<unknown>) => request(), onSuccess: invalidate })
  const remove = useMutation({
    mutationFn: async () => api.delete(path),
    onSuccess: () => {
      void client.invalidateQueries({ queryKey: ['projects', accountId] })
      navigate('/projects')
    },
  })
  const [deleteProject, setDeleteProject] = useState(false)
  useEffect(() => () => abort.current?.abort(), [])

  const handlePaste = useEffectEvent((event: ClipboardEvent) => {
    if (!project.data || event.defaultPrevented || !event.clipboardData) return
    const target = event.target
    if (target instanceof HTMLElement && (target.isContentEditable || target.closest('input:not([type="file"]), textarea'))) return

    const { files, items } = event.clipboardData
    const clipboardFiles = files.length ? Array.from(files) : Array.from(items, (item) => item.getAsFile())
    const images = clipboardFiles.filter((file): file is File => !!file?.type.startsWith('image/'))
    if (!images.length) return

    event.preventDefault()
    if (abort.current || active || jobs.isPending) {
      setPasteError('현재 작업이 끝난 뒤 사진을 다시 붙여넣어 주세요.')
      return
    }
    void uploadFiles(images.map((file, index) =>
      file.name ? file : new File([file], `붙여넣은 사진 ${index + 1}`, { type: file.type })))
  })

  useEffect(() => {
    const onPaste = (event: ClipboardEvent) => handlePaste(event)
    document.addEventListener('paste', onPaste)
    return () => document.removeEventListener('paste', onPaste)
  }, [])

  async function uploadFiles(files: File[]) {
    if (!files.length || abort.current) return
    if (!moderation.canUpload) {
      setPasteError('원본 검사 정책을 확인하고 전송 동의가 필요한 경우 먼저 동의해 주세요.')
      return
    }
    const controller = new AbortController()
    abort.current = controller
    setPasteError('')
    setUploading(true)
    const update = (index: number, patch: Partial<Upload>) =>
      setUpload((previous) => previous.map((item, i) => i === index ? { ...item, ...patch } : item))
    setUpload(files.map((file) => ({ file, status: '대기', sent: 0 })))
    try {
      for (const [index, file] of files.entries()) {
        if (controller.signal.aborted) { update(index, { status: '취소' }); continue }
        update(index, { status: '업로드 중' })
        try {
          await api.post(path + '/media', file, {
            params: { name: file.name, moderationConsent: moderation.consent }, headers: { 'Content-Type': 'application/octet-stream' },
            signal: controller.signal, timeout: 180_000,
            onUploadProgress: (event) => update(index, { sent: Math.min(file.size, event.loaded) }),
          })
          update(index, { status: '완료', sent: file.size })
        } catch (error) {
          update(index, controller.signal.aborted ? { status: '취소' } : { status: '실패', error: errorMessage(error) })
        }
      }
    } finally {
      abort.current = null
      setUploading(false)
      invalidate()
    }
  }

  function rename(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const title = String(new FormData(event.currentTarget).get('title'))
    actions.mutate(() => api.patch(path, { title }))
  }

  function render(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const form = new FormData(event.currentTarget)
    actions.mutate(() => api.post(path + '/render', { aspect: form.get('aspect') }))
  }

  const hasPhotos = !!photos.data?.usage.count
  if (project.isPending) return <main className="workspace-main"><p role="status">프로젝트를 불러오는 중…</p></main>
  if (!project.data) return <main className="workspace-main"><Link className="back-link" to="/projects"><ArrowLeft size={16} /> 내 프로젝트</Link>
    <Notice>{errorMessage(project.error)}</Notice></main>

  return <main className="workspace-main">
    <Link className="back-link" to="/projects"><ArrowLeft size={16} /> 내 프로젝트</Link>
    <div className="page-heading"><h1>{project.data.title}</h1>
      <button className="button outline" disabled={active || uploading} type="button" onClick={() => setDeleteProject(!deleteProject)}>
        <Trash2 size={16} /> 프로젝트 삭제</button></div>
    {deleteProject && <section className="panel project-section">
      <p>이 프로젝트와 등록한 원본, 완성 영상을 삭제할까요?</p>
      <button className="button outline" type="button" onClick={() => setDeleteProject(false)}>취소</button>
      <button className="button primary" disabled={remove.isPending || active || uploading} onClick={() => remove.mutate()}>삭제 확인</button>
      <Notice>{remove.error && errorMessage(remove.error)}</Notice>
    </section>}
    <form className="panel project-create" onSubmit={rename} key={project.data.title}>
      <Field label="프로젝트 이름" name="title" maxLength={100} required defaultValue={project.data.title} />
      <button className="button outline" disabled={actions.isPending}>이름 저장</button>
    </form>
    <Notice>{actions.error && errorMessage(actions.error)}</Notice>
    <div className="project-layout">
      <section className="panel project-section">
        <h2>원본 미디어</h2>
        {photos.data && <p className="intro">{photos.data.usage.count}개 · {bytesText(photos.data.usage.bytes)}
          {policy.data?.limits && <> / 최대 {policy.data.limits.maxFiles}개 · {bytesText(policy.data.limits.maxUploadBytes ?? 0)}</>}
          {policy.data?.administratorExemption && <> · 관리자 일반 한도 면제</>}</p>}
        <p className="intro">JPG·PNG·HEIC·HEIF·MP4·MOV · 파일당 32 MiB</p>
        <p className="intro">복사한 사진이나 스크린샷은 Ctrl+V 또는 Cmd+V로 추가할 수 있습니다.</p>
        <MediaModerationConsent moderation={moderation} busy={uploading} />
        <label className="button outline project-upload"><ImagePlus size={17} /> 원본 선택
          <input aria-label="원본 선택" type="file" accept=".jpg,.jpeg,.png,.heic,.heif,.mp4,.mov,image/jpeg,image/png,image/heic,image/heif,video/mp4,video/quicktime" multiple
            disabled={uploading || active || jobs.isPending || !moderation.canUpload} onChange={(event) => {
              void uploadFiles(Array.from(event.currentTarget.files ?? []))
              event.currentTarget.value = ''
            }} /></label>
        {uploading && <button className="button outline" onClick={() => abort.current?.abort()}>업로드 취소</button>}
        {upload.length > 0 && <details className="upload-log" open={uploading || upload.some((item) => item.status === '실패')}>
          <summary>업로드 기록 · {upload.filter((item) => item.status === '완료').length}/{upload.length} 완료</summary>
          <ul>{upload.map((item, index) => <li key={index}>{item.file.name} · {item.status}
            {item.status === '업로드 중' && <progress max={Math.max(1, item.file.size)} value={item.sent} />}
            {item.error && <small>{item.error}</small>}</li>)}</ul>
          {!uploading && upload.some((item) => item.status === '실패') && <button className="button outline small"
            disabled={active || !moderation.canUpload} onClick={() => void uploadFiles(upload.filter((item) => item.status === '실패').map((item) => item.file))}>실패 항목 다시 시도</button>}
        </details>}
        <Notice>{pasteError}</Notice>
        <Notice>{photos.error && errorMessage(photos.error)}</Notice>
        {photos.isSuccess && !hasPhotos && <p className="intro">등록된 원본이 없습니다.</p>}
        <ul className="photo-list">{photos.data?.items.map((photo) => <li key={photo.id}><div>
          <strong>{photo.label}</strong><small>{bytesText(photo.bytes)}{photo.durationMs != null && <> · {photo.durationMs / 1000}초</>} · {dateText(photo.expiresAt)}까지</small></div>
          <button className="icon-button" disabled={active || uploading || actions.isPending} aria-label={photo.label + ' 삭제'}
            onClick={() => actions.mutate(() => api.delete(path + '/media/' + photo.id))}><Trash2 size={16} /></button></li>)}</ul>
        <Pager page={photoPage} change={setPhotoPage} more={!!photos.data?.hasMore} />
      </section>
      <div className="project-results">
        <section className="panel project-section">
          <h2>MP4 만들기</h2>
          <Link className="button primary editor-link" to={path + '/edit'}>장면 편집</Link>
          <p className="intro">사진 개수와 동영상 재생 시간을 기준으로 전체 영상 길이를 정합니다.</p>
          {hasPhotos && <p className="intro" role="status">
            {estimate.isFetching ? '예상 길이 계산 중' : estimate.isSuccess &&
              `예상 길이 ${estimate.data.durationMs / 1000}초${estimate.data.capped ? ' (이용 한도 적용)' : ''}`}
          </p>}
          <Notice>{hasPhotos && estimate.error && errorMessage(estimate.error)}</Notice>
          {photos.data && <form className="video-form" onSubmit={render}>
            <label className="field">화면 비율<select name="aspect">{Object.entries(aspects).map(([key, label]) =>
              <option key={key} value={key}>{label}</option>)}</select></label>
            <button className="button primary" disabled={!hasPhotos || uploading || active || actions.isPending || !policy.data}>
              <Film size={17} /> 영상 생성</button>
          </form>}
          <Notice>{policy.error && errorMessage(policy.error)}</Notice>
        </section>
        <section className="panel project-section">
          <h2>영상 작업</h2>
          <Notice>{jobs.error && errorMessage(jobs.error)}</Notice>
          {jobs.data?.length === 0 && <p className="intro">아직 영상 생성 요청이 없습니다.</p>}
          <ul className="job-list">{jobs.data?.map((job) => <li key={job.id}>
            <div><strong>{jobStatus[job.status]}</strong><small>{aspects[job.aspect]} · {job.durationMs / 1000}초 · {dateText(job.createdAt)}</small></div>
            {job.status === 'RENDERING' && <p role="status">{job.processedPhotos < job.totalPhotos
              ? `장면 처리 ${job.processedPhotos}/${job.totalPhotos}` : 'MP4 인코딩 중'}</p>}
            {job.errorCode && <Notice>{failures[job.errorCode] ?? '영상을 생성하지 못했습니다. 사진을 확인한 후 다시 시도해 주세요.'}</Notice>}
            {job.status === 'QUEUED' && <button className="button outline small" disabled={actions.isPending}
              onClick={() => actions.mutate(() => api.post('/jobs/' + job.id + '/cancel'))}>대기 취소</button>}
            {(job.status === 'FAILED' || job.status === 'CANCELLED') && <button className="button outline small"
              disabled={actions.isPending || active || uploading || !hasPhotos} onClick={() =>
                actions.mutate(() => api.post('/jobs/' + job.id + '/retry'))}>다시 생성</button>}
            {job.status === 'COMPLETED' && (job.expiresAt ? <VideoResult id={job.id} expires={job.expiresAt} editor={path + '/edit'}
              remove={() => actions.mutate(() => api.delete('/videos/' + job.id))} /> : <p className="intro">보관이 종료된 영상입니다.</p>)}
          </li>)}</ul>
        </section>
      </div>
    </div>
  </main>
}

export function VideoResult({ id, expires, editor, remove }: { id: string; expires: string; editor?: string; remove?: () => void }) {
  const url = '/api/v1/videos/' + id
  const [preview, setPreview] = useState(0)
  const [playerError, setPlayerError] = useState(false)
  const action = useMutation({ mutationFn: async (type: 'preview' | 'download') => {
    await api.post('/videos/' + id + '/ticket')
    if (type === 'preview') {
      setPlayerError(false)
      setPreview((n) => n + 1)
    } else {
      window.location.assign(url + '/download')
    }
  } })
  return <>
    <p className="intro">{dateText(expires)}까지 보관</p>
    <div className="video-actions">
      <button className="button outline small" disabled={action.isPending} onClick={() => action.mutate('preview')}><Play size={15} /> 미리보기</button>
      <button className="button outline small" disabled={action.isPending} onClick={() => action.mutate('download')}><Download size={15} /> MP4 다운로드</button>
      {editor && <Link className="button outline small" to={editor}>다시 편집</Link>}
      {remove && <button className="button outline small" onClick={remove}>영상 삭제</button>}
    </div>
    <Notice>{action.error && errorMessage(action.error)}</Notice>
    {preview > 0 && <video key={preview} controls playsInline preload="metadata" src={url + '/preview'} onError={() => setPlayerError(true)} />}
    {playerError && <Notice>미리보기를 다시 열어 주세요.</Notice>}
  </>
}

export function Pager({ page, more, change }: { page: number; more: boolean; change: (page: number) => void }) {
  if (page === 0 && !more) return null
  return <div className="video-actions"><button className="button outline small" disabled={page === 0} onClick={() => change(page - 1)}>이전</button>
    <span>{page + 1} 페이지</span><button className="button outline small" disabled={!more} onClick={() => change(page + 1)}>다음</button></div>
}
