import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { api, errorMessage } from './api'
import { Pager } from './Projects'
import { Notice, dateText } from './ui'

const path = '/admin/shorts/prompt-videos'
const maxResults = 3
const active = ['QUEUED', 'SUBMITTING', 'GENERATING', 'ASSEMBLING']
const durations = [
  { value: '8', seconds: 8, scenes: 1 },
  { value: '30-low', seconds: 30, scenes: 1 },
  { value: '30', seconds: 30, scenes: 4 },
  { value: '45', seconds: 45, scenes: 6 },
  { value: '60', seconds: 60, scenes: 8 },
]
const shortClip = durations[0]
const statuses: Record<string, string> = {
  QUEUED: '대기 중', SUBMITTING: '요청 보내는 중', GENERATING: '생성 중',
  ASSEMBLING: '장면 연결 중', COMPLETED: '생성 완료', FAILED: '생성 실패', EXPIRED: '보관 기간 만료',
}
const errors: Record<string, string> = {
  PROVIDER_REJECTED: '공급자가 생성 결과를 제공하지 않았습니다.',
  PROVIDER_ERROR: '영상 생성 서비스에 요청하지 못했습니다.',
  PROVIDER_TIMEOUT: '영상 생성이 제한 시간 안에 끝나지 않았습니다.',
  INVALID_VIDEO_OUTPUT: '영상 결과 형식을 확인할 수 없습니다.',
  ASSEMBLY_FAILED: '생성한 장면을 연결하지 못했습니다.',
}
type Video = {
  id: string; status: string; aspect: string; errorCode: string | null; createdAt: string; expiresAt: string | null
  seconds: number; totalScenes: number; completedScenes: number; mode?: 'FULL' | 'LOW_COST'; replacementScene?: number | null; canRegenerate?: boolean
}

export function PromptVideos({ accountId }: { accountId: string }) {
  const [page, setPage] = useState(0)
  const [prompt, setPrompt] = useState('')
  const [consent, setConsent] = useState(false)
  const [duration, setDuration] = useState(shortClip)
  const [count, setCount] = useState(1)
  const [selected, setSelected] = useState<string[]>([])
  const [caption, setCaption] = useState('')
  const lowCost = duration.value === '30-low'
  const [revision, setRevision] = useState<{ id: string; scene: number; prompt: string; caption: string; consent: boolean } | null>(null)
  const client = useQueryClient()
  const key = ['prompt-videos', accountId]
  const videos = useQuery({
    queryKey: [...key, page],
    queryFn: async () => (await api.get<{ enabled: boolean; items: Video[]; hasMore: boolean }>(path, { params: { page } })).data,
    refetchInterval: (query) => query.state.data?.items.some((item) => active.includes(item.status)) ? 2500 : false,
  })
  const create = useMutation({
    mutationFn: async (aspect: FormDataEntryValue | null) => {
      const video = { prompt, aspect, consent, seconds: duration.seconds, ...(lowCost ? { mode: 'LOW_COST', caption: caption.trim() } : {}) }
      if (count === 1) {
        await api.post(path, video)
      } else {
        await api.post(path + '/batch', { video, count })
      }
    },
    onSuccess: () => {
      setPrompt('')
      setCaption('')
      setConsent(false)
      setPage(0)
      void client.invalidateQueries({ queryKey: key })
    },
  })
  const activeGeneration = !!videos.data?.items.some((item) => active.includes(item.status))
  const regenerate = useMutation({
    mutationFn: (input: NonNullable<typeof revision>) => api.post(path + '/' + input.id + '/scenes/' + input.scene + '/regenerate', {
      prompt: input.prompt, consent: input.consent, ...(input.caption.trim() ? { caption: input.caption.trim() } : {}),
    }),
    onSuccess: () => {
      setRevision(null)
      setPage(0)
      void client.invalidateQueries({ queryKey: key })
    },
  })
  const download = useMutation({
    mutationFn: async ({ endpoint, filename }: { endpoint: string; filename: string }) => {
      const { data } = await api.get<Blob>(path + endpoint, { responseType: 'blob', timeout: 120_000 })
      const url = URL.createObjectURL(data)
      const link = document.createElement('a')
      link.href = url
      link.download = filename
      link.click()
      setTimeout(() => URL.revokeObjectURL(url), 1000)
    },
  })
  const ready = videos.data?.items.filter((item) =>
    item.status === 'COMPLETED' && item.expiresAt && Date.parse(item.expiresAt) > Date.now()) ?? []
  const selection = selected.filter((id) => ready.some((item) => item.id === id))

  return <section className="panel project-section shorts-form">
    <h2>프롬프트로 영상 만들기</h2>
    <p className="intro">장면과 움직임을 입력하면 Google Veo로 최대 {maxResults}개의 하이라이트 영상을 만듭니다.</p>
    {videos.data && !videos.data.enabled && <Notice>
      서버의 Gemini 영상 API 키, 프롬프트 암호화 키, 장면당 예약액을 확인해 주세요.
    </Notice>}
    {videos.data?.enabled && <form className="shorts-form" onSubmit={(event) => {
      event.preventDefault()
      create.mutate(new FormData(event.currentTarget).get('aspect'))
    }}>
      <label className="field">영상 프롬프트<textarea name="prompt" required rows={4} maxLength={2000} value={prompt}
        placeholder="예시: 해 질 무렵 해변의 파도가 잔잔하게 밀려오고 카메라가 천천히 앞으로 이동합니다."
        onChange={(event) => setPrompt(event.target.value)} /></label>
      <label className="field">생성 영상 비율<select name="aspect" defaultValue="9:16">
        <option value="9:16">세로 9:16</option><option value="16:9">가로 16:9</option>
      </select></label>
      <label className="field">생성 영상 개수<select value={count} onChange={(event) => {
        setCount(Number(event.target.value))
        setConsent(false)
      }}>
        {Array.from({ length: maxResults }, (_, index) => index + 1).map((amount) =>
          <option value={amount} key={amount}>{amount}개</option>)}
      </select></label>
      <label className="field">생성 영상 길이<select value={duration.value} onChange={(event) => {
        setDuration(durations.find((item) => item.value === event.target.value) ?? shortClip)
        setConsent(false)
      }}>
        {durations.map((item) => <option key={item.value} value={item.value}>
          {item.value === '30-low' ? '30초 저비용 · Veo 1회' : `${item.seconds}초 · ${item.scenes}장면`}
        </option>)}
      </select></label>
      {lowCost && <>
        <p className="intro">처음 약 8초는 Veo 영상입니다. 이후에는 스틸 이미지와 자막을 사용합니다.</p>
        <label className="field">화면 자막<textarea required maxLength={100} rows={2} value={caption}
          onChange={(event) => setCaption(event.target.value)} /></label>
      </>}
      <label className="shorts-check"><input type="checkbox" checked={consent} onChange={(event) => setConsent(event.target.checked)} />
        프롬프트를 Google에 보내고 {duration.scenes * count}장면의 생성 비용을 월 AI 예산에서 예약하는 데 동의합니다.
      </label>
      <button className="button primary" disabled={!consent || !prompt.trim() || (lowCost && !caption.trim()) || create.isPending ||
        activeGeneration || regenerate.isPending}>프롬프트 영상 생성</button>
    </form>}
    <Notice>{videos.error && errorMessage(videos.error)}</Notice>
    <Notice>{create.error && errorMessage(create.error)}</Notice>
    <Notice>{download.error && errorMessage(download.error)}</Notice>
    <Notice>{regenerate.error && errorMessage(regenerate.error)}</Notice>
    {ready.length > 0 && <button className="button outline small" type="button"
      disabled={selection.length < 2 || download.isPending} onClick={() => {
        const query = new URLSearchParams(selection.map((id) => ['clips', id]))
        download.mutate({ endpoint: '/archive?' + query, filename: 'prompt-highlights.zip' })
      }}>선택한 영상 ZIP 다운로드 ({selection.length})</button>}
    {!!videos.data?.items.length && <ul className="job-list">{videos.data.items.map((item) => <li key={item.id}>
      <div><strong>{statuses[item.status] ?? item.status}</strong>
        <small>{item.aspect} · {item.seconds}초{item.mode === 'LOW_COST' ? ' 저비용' : ''} · {dateText(item.createdAt)}</small>
      </div>
      {item.replacementScene
        ? <p className="intro">{item.replacementScene}번 장면 재생성 · {item.completedScenes}/1 완료</p>
        : item.totalScenes > 1 && <p className="intro">장면 {item.completedScenes}/{item.totalScenes} 완료</p>}
      {item.errorCode && <Notice>{errors[item.errorCode]}</Notice>}
      {ready.includes(item) && <div className="video-actions">
        <label className="shorts-check"><input type="checkbox" checked={selection.includes(item.id)}
          disabled={!selection.includes(item.id) && selection.length >= maxResults} onChange={(event) =>
            setSelected(event.target.checked ? [...selection, item.id] : selection.filter((id) => id !== item.id))} />
          ZIP에 추가</label>
        <button className="button outline" type="button" disabled={download.isPending}
          onClick={() => download.mutate({ endpoint: '/' + item.id + '/download', filename: 'short-' + item.id + '.mp4' })}>MP4 다운로드</button>
      </div>}
      {videos.data?.enabled && item.canRegenerate && !activeGeneration && revision?.id !== item.id &&
        <button className="button outline" type="button" onClick={() =>
          setRevision({ id: item.id, scene: 1, prompt: '', caption: '', consent: false })}>장면 다시 생성</button>}
      {revision?.id === item.id && <form className="shorts-form" onSubmit={(event) => {
        event.preventDefault()
        regenerate.mutate(revision)
      }}>
        <p className="intro">선택한 장면을 교체한 새 MP4를 만듭니다. 기존 MP4도 다운로드할 수 있습니다.</p>
        <label className="field">다시 만들 장면<select value={revision.scene}
          onChange={(event) => setRevision({ ...revision, scene: Number(event.target.value) })}>
          {Array.from({ length: item.totalScenes }, (_, index) =>
            <option key={index} value={index + 1}>{index + 1}번 장면</option>)}
        </select></label>
        <label className="field">장면 프롬프트<textarea required maxLength={2000} rows={3} value={revision.prompt}
          onChange={(event) => setRevision({ ...revision, prompt: event.target.value })} /></label>
        {item.mode === 'LOW_COST' && <label className="field">새 영상의 화면 자막<textarea required maxLength={100}
          value={revision.caption} onChange={(event) => setRevision({ ...revision, caption: event.target.value })} /></label>}
        <label className="shorts-check"><input type="checkbox" checked={revision.consent}
          onChange={(event) => setRevision({ ...revision, consent: event.target.checked })} />
          장면 한 개의 생성 비용을 월 AI 예산에서 예약하는 데 동의합니다.
        </label>
        <div className="video-actions">
          <button className="button primary" disabled={!revision.consent || !revision.prompt.trim() ||
            (item.mode === 'LOW_COST' && !revision.caption.trim()) || activeGeneration || create.isPending || regenerate.isPending}>선택 장면 재생성</button>
          <button className="button outline" type="button" disabled={regenerate.isPending} onClick={() => setRevision(null)}>닫기</button>
        </div>
      </form>}
    </li>)}</ul>}
    <Pager page={page} change={setPage} more={!!videos.data?.hasMore} />
  </section>
}
