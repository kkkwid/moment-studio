import { useId, useState } from 'react'
import type { FormEvent, ReactNode } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { ArrowDown, ArrowLeft, ArrowUp, Clapperboard, Film, Plus, Save, Trash2 } from 'lucide-react'
import { Link, useNavigate, useParams } from 'react-router-dom'
import { api, errorMessage } from './api'
import { Notice } from './ui'
import { useVideoPolicy } from './VideoPolicy'
import { EditSuggestion } from './EditSuggestion'

const ratios = { LANDSCAPE: '가로 16:9', PORTRAIT: '세로 9:16', SQUARE: '정사각형 1:1', SOCIAL: '세로 4:5' } as const
const qualities = { HD: 'HD 720p', FHD: 'FHD 1080p' } as const
const fills = { FIT: '원본 전체와 여백', CROP: '가득 채우기', BLUR: '흐린 배경' } as const
const tracks = { NONE: '없음', AMBIENT: '잔잔한 앰비언트', PULSE: '경쾌한 펄스' } as const
const tones = { ORIGINAL: '원본 색감', WARM: '따뜻하게', COOL: '차갑게', MONO: '흑백' } as const
const motions = { STILL: '고정', ZOOM_IN: '확대', ZOOM_OUT: '축소', PAN: '가로 이동' } as const
const transitions = { CUT: '바로 전환', FADE: '검정 페이드' } as const
export type Source = { id: string; label: string; format: string; durationMs: number | null; audio: boolean }
type Scene = {
  sourceId: string; start: number; length: number; caption: string
  tone: keyof typeof tones; motion: keyof typeof motions; transition: keyof typeof transitions
}
export type Plan = {
  aspect: keyof typeof ratios; quality: keyof typeof qualities; fit: keyof typeof fills; music: keyof typeof tracks
  musicVolume: number; originalVolume: number; scenes: Scene[]
}
type EditorResponse = { revision: number; plan: Plan | null; sources: Source[]; template: Template }
type Template = 'DIRECT' | 'TRAVEL' | 'HIGHLIGHTS' | 'MONO'
const defaultPlan: Plan = { aspect: 'LANDSCAPE', quality: 'FHD', fit: 'FIT', music: 'NONE', musicVolume: 25, originalVolume: 100, scenes: [] }

export function EditorRoute({ accountId }: { accountId: string }) {
  const { id } = useParams()
  const path = '/projects/' + id
  const doc = useQuery({ queryKey: ['edit-plan', accountId, id], queryFn: async () =>
    (await api.get<EditorResponse>(path + '/edit-plan')).data })
  return <main className="workspace-main">
    <Link className="back-link" to={path}><ArrowLeft size={16} /> 프로젝트로 돌아가기</Link>
    <div className="page-heading"><div><h1>장면 편집</h1><p className="intro">장면 순서와 길이를 설정하고 새 MP4를 만드세요.</p></div></div>
    {doc.isPending && <p role="status">편집 내용을 불러오는 중…</p>}
    <Notice>{doc.error && errorMessage(doc.error)}</Notice>
    {doc.data && <EditorForm key={id} accountId={accountId} id={id!} initial={doc.data} />}
  </main>
}

function EditorForm({ accountId, id, initial }: { accountId: string; id: string; initial: EditorResponse }) {
  const path = '/projects/' + id
  const navigate = useNavigate()
  const client = useQueryClient()
  const [plan, setPlan] = useState(initial.plan ?? defaultPlan)
  const [revision, setRevision] = useState(initial.revision)
  const [template, setTemplate] = useState<Template>(initial.template)
  const [sourceId, setSourceId] = useState(initial.sources[0]?.id ?? '')
  const [scenePage, setScenePage] = useState(0)
  const [beforeSuggestion, setBeforeSuggestion] = useState<{ plan: Plan; template: Template; page: number }>()
  const sources = initial.sources
  const byId = new Map(sources.map((source) => [source.id, source]))
  const selectedSource = byId.has(sourceId) ? sourceId : sources[0]?.id ?? ''
  const lastPage = Math.max(0, Math.ceil(plan.scenes.length / 20) - 1)
  const currentPage = Math.min(scenePage, lastPage)
  const seconds = plan.scenes.reduce((sum, scene) => sum + scene.length, 0) / 10
  const policy = useVideoPolicy(accountId)
  const max = Math.min(1800, policy.data?.limits?.maxDurationSeconds ?? 1800)
  const missingSources = plan.scenes.some((scene) => !byId.has(scene.sourceId))
  const settingsChanged = template !== initial.template || JSON.stringify(plan) !== JSON.stringify(initial.plan ?? defaultPlan)
  const canSave = !missingSources && (plan.scenes.length > 0 || settingsChanged) && seconds <= 1800
  const canRender = !missingSources && plan.scenes.length > 0 && seconds <= max && policy.isSuccess

  const save = useMutation({
    mutationFn: async (render: boolean) => {
      const document = (await api.put<EditorResponse>(path + '/edit-plan', { revision, plan, template })).data
      setRevision(document.revision)
      client.setQueryData(['edit-plan', accountId, id], document)
      if (render) {
        await api.post(path + '/render-edit', { revision: document.revision })
        await client.invalidateQueries({ queryKey: ['jobs', accountId, id] })
        navigate(path)
      }
    },
  })
  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const button = (event.nativeEvent as SubmitEvent).submitter
    const render = button instanceof HTMLButtonElement && button.value === 'render'
    if (render ? canRender : canSave) save.mutate(render)
  }
  function set<K extends keyof Plan>(key: K, value: Plan[K]) {
    setPlan((previous) => ({ ...previous, [key]: value }))
    save.reset()
  }
  function updateScene(index: number, delta: Partial<Scene>) {
    set('scenes', plan.scenes.map((scene, i) => i === index ? { ...scene, ...delta } : scene))
  }
  function move(index: number, offset: number) {
    const next = [...plan.scenes]
    const other = index + offset
    const shifted = next[index]
    next[index] = next[other]
    next[other] = shifted
    set('scenes', next)
  }
  function newScene(source: Source): Scene {
    return { sourceId: source.id, start: 0, length: Math.min(15, source.durationMs === null ? 15 : Math.floor(source.durationMs / 100)),
      caption: '', tone: template === 'TRAVEL' ? 'WARM' : template === 'MONO' ? 'MONO' : template === 'HIGHLIGHTS' ? 'COOL' : 'ORIGINAL',
      motion: source.durationMs === null && template === 'TRAVEL' ? 'ZOOM_IN' : 'STILL',
      transition: template === 'TRAVEL' ? 'FADE' : 'CUT' }
  }
  function add(all: boolean) {
    const selected = all ? sources.filter((source) => !plan.scenes.some((scene) => scene.sourceId === source.id))
      : sources.filter((source) => selectedSource === source.id)
    set('scenes', [...plan.scenes, ...selected.slice(0, 1000 - plan.scenes.length).map(newScene)])
  }
  function apply(value: Template) {
    setTemplate(value)
    save.reset()
    if (value === 'DIRECT') return
    const travel = value === 'TRAVEL'
    const fast = value === 'HIGHLIGHTS'
    setPlan((previous) => ({ ...previous, music: travel ? 'AMBIENT' : fast ? 'PULSE' : 'NONE',
      fit: travel ? 'BLUR' : fast ? 'CROP' : 'FIT',
      scenes: previous.scenes.map((scene) => ({ ...scene, tone: travel ? 'WARM' : fast ? 'COOL' : 'MONO',
        motion: travel && byId.get(scene.sourceId)?.durationMs === null ? 'ZOOM_IN' : 'STILL',
        transition: travel ? 'FADE' : 'CUT' })),
    }))
  }
  return <>
    <EditSuggestion path={path} plan={plan} sources={sources} disabled={save.isPending || !policy.isSuccess}
      apply={(suggestion) => {
        setBeforeSuggestion({ plan, template, page: scenePage })
        setPlan(suggestion)
        setTemplate('DIRECT')
        setScenePage(0)
        save.reset()
      }} />
    <form onSubmit={submit} className="editor-layout">
    <fieldset className="panel project-section editor-options" disabled={save.isPending}>
      <legend>출력 및 스타일</legend>
      <Select label="스타일 템플릿" value={template} options={{ DIRECT: '직접 설정', TRAVEL: '차분한 여행', HIGHLIGHTS: '빠른 하이라이트', MONO: '흑백 기록' }} change={apply} />
      <Select label="화면 비율" value={plan.aspect} options={ratios} change={(value) => set('aspect', value)} />
      <Select label="해상도" value={plan.quality} options={qualities} change={(value) => set('quality', value)} />
      <Select label="화면 채우기" value={plan.fit} options={fills} change={(value) => set('fit', value)} />
      <Select label="배경음악" value={plan.music} options={tracks} change={(value) => set('music', value)} />
      <NumberField label="배경음악 볼륨 (%)" value={plan.musicVolume} min={0} max={100} change={(value) => set('musicVolume', value)} />
      <NumberField label="원본 소리 볼륨 (%)" value={plan.originalVolume} min={0} max={100} change={(value) => set('originalVolume', value)} />
    </fieldset>
    <fieldset className="panel project-section editor-timeline" disabled={save.isPending}>
      <legend>타임라인</legend>
      {beforeSuggestion && <div className="video-actions">
        <button className="button outline small" type="button" onClick={() => {
          setPlan(beforeSuggestion.plan)
          setTemplate(beforeSuggestion.template)
          setScenePage(beforeSuggestion.page)
          setBeforeSuggestion(undefined)
          save.reset()
        }}>제안 적용 취소</button>
      </div>}
      <div className="editor-summary"><strong>총 {seconds.toLocaleString('ko-KR')}초</strong>
        <span>{plan.scenes.length}장면 · 최대 {max.toLocaleString('ko-KR')}초</span></div>
      <div className="editor-add">
        <label className="field">추가할 원본<select value={selectedSource} disabled={!sources.length}
          onChange={(event) => setSourceId(event.target.value)}>
          {!sources.length && <option value="">등록된 원본 없음</option>}
          {sources.map((source) => <option key={source.id} value={source.id}>{source.label}</option>)}
        </select></label>
        <button className="button outline" type="button" disabled={!selectedSource || plan.scenes.length >= 1000} onClick={() => add(false)}><Plus size={16} /> 장면 추가</button>
        <button className="button outline" type="button" disabled={!sources.length || plan.scenes.length >= 1000} onClick={() => add(true)}>원본 모두 추가</button>
      </div>
      {!sources.length ? <p className="intro"><Link className="back-link" to={path}>프로젝트에서 원본 등록</Link></p>
        : !plan.scenes.length && <p className="intro">타임라인에 장면을 추가해 주세요.</p>}
      <ol className="editor-scenes">{plan.scenes.slice(currentPage * 20, (currentPage + 1) * 20).map((scene, pageIndex) => {
        const index = currentPage * 20 + pageIndex
        return <SceneEditor key={index}
        scene={scene} index={index} all={sources} count={plan.scenes.length} update={(delta) => updateScene(index, delta)}
        move={(offset) => move(index, offset)} remove={() => set('scenes', plan.scenes.filter((_, i) => i !== index))}
        replace={(id) => {
          const source = byId.get(id)
          if (source) updateScene(index, { sourceId: id, start: 0,
            length: Math.min(scene.length, source.durationMs === null ? scene.length : Math.floor(source.durationMs / 100)),
            motion: source.durationMs === null ? scene.motion : 'STILL' })
        }} />
      })}</ol>
      {lastPage > 0 && <div className="video-actions">
        <button className="button outline small" type="button" disabled={currentPage === 0} onClick={() => setScenePage(currentPage - 1)}>이전 장면</button>
        <span>{currentPage + 1} / {lastPage + 1} 페이지</span>
        <button className="button outline small" type="button" disabled={currentPage === lastPage} onClick={() => setScenePage(currentPage + 1)}>다음 장면</button>
      </div>}
      <Notice>{save.error && errorMessage(save.error)}</Notice>
      <Notice good>{save.isSuccess && '편집 내용을 저장했습니다.'}</Notice>
      {seconds > max && <Notice>현재 이용 한도 내에서 생성하려면 장면 길이를 줄여 주세요.</Notice>}
      <div className="video-actions">
        <button className="button outline" type="submit" value="save" disabled={!canSave}><Save size={16} /> 편집 저장</button>
        <button className="button primary" type="submit" value="render" disabled={!canRender}>
          <Film size={16} /> 편집한 영상 생성</button>
      </div>
    </fieldset>
    </form>
  </>
}

function SceneEditor({ scene, index, all, count, update, move, remove, replace }: {
  scene: Scene; index: number; all: Source[]; count: number; update: (delta: Partial<Scene>) => void
  move: (offset: number) => void; remove: () => void; replace: (id: string) => void
}) {
  const source = all.find((item) => item.id === scene.sourceId)
  const clipLength = source?.durationMs != null ? Math.floor(source.durationMs / 100) : null
  return <li className="editor-scene">
    <div className="editor-scene-title"><strong><Clapperboard size={16} /> 장면 {index + 1}</strong><div>
      <button className="icon-button" type="button" disabled={index === 0} aria-label={`장면 ${index + 1} 위로`} onClick={() => move(-1)}><ArrowUp size={16} /></button>
      <button className="icon-button" type="button" disabled={index + 1 >= count} aria-label={`장면 ${index + 1} 아래로`} onClick={() => move(1)}><ArrowDown size={16} /></button>
      <button className="icon-button" type="button" aria-label={`장면 ${index + 1} 삭제`} onClick={remove}><Trash2 size={16} /></button>
    </div></div>
    <label className="field">장면 원본<select value={scene.sourceId} onChange={(event) => replace(event.target.value)}>
      {!source && <option value={scene.sourceId}>원본이 만료됐거나 삭제됨</option>}
      {all.map((item) => <option key={item.id} value={item.id}>{item.label}</option>)}</select></label>
    <div className="editor-fields">
      {clipLength != null && <NumberField label="시작 위치 (초)" value={scene.start / 10} min={0}
        max={Math.max(0, (clipLength - scene.length) / 10)} step={0.1} change={(value) => update({ start: Math.round(value * 10) })} />}
      <NumberField label="장면 길이 (초)" value={scene.length / 10} min={0.1}
        max={clipLength == null ? 1800 : Math.max(0.1, (clipLength - scene.start) / 10)} step={0.1}
        change={(value) => update({ length: Math.round(value * 10) })} />
      <Select label="색감" value={scene.tone} options={tones} change={(value) => update({ tone: value })} />
      {source?.durationMs === null && <Select label="카메라 움직임" value={scene.motion} options={motions} change={(value) => update({ motion: value })} />}
      <Select label="전환 효과" value={scene.transition} options={transitions} change={(value) => update({ transition: value })} />
    </div>
    <label className="field">자막<textarea maxLength={200} rows={2} value={scene.caption}
      onChange={(event) => update({ caption: event.target.value })} /></label>
  </li>
}

function Select<T extends string>({ label, value, options, change }: {
  label: ReactNode; value: T; options: Record<T, string>; change: (value: T) => void
}) {
  const id = useId()
  return <div className="field"><label htmlFor={id}>{label}</label>
    <select id={id} value={value} onChange={(event) => change(event.target.value as T)}>
      {Object.entries(options).map(([key, text]) => <option key={key} value={key}>{String(text)}</option>)}
    </select>
  </div>
}

function NumberField({ label, value, min, max, step = 1, change }: {
  label: string; value: number; min: number; max: number; step?: number; change: (value: number) => void
}) {
  return <label className="field">{label}<input type="number" value={value || (min === 0 ? 0 : '')}
    min={min} max={max} step={step} required onChange={(event) => change(Number(event.target.value))} /></label>
}
