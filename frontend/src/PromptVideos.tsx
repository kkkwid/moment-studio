import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { api, errorMessage } from './api'
import { Pager } from './Projects'
import { Notice, dateText } from './ui'

const path = '/admin/shorts/prompt-videos'
const active = ['QUEUED', 'SUBMITTING', 'GENERATING']
const statuses: Record<string, string> = {
  QUEUED: '대기 중', SUBMITTING: '요청 보내는 중', GENERATING: '생성 중',
  COMPLETED: '생성 완료', FAILED: '생성 실패', EXPIRED: '보관 기간 만료',
}
const errors: Record<string, string> = {
  PROVIDER_REJECTED: '공급자가 생성 결과를 제공하지 않았습니다.',
  PROVIDER_ERROR: '영상 생성 서비스에 요청하지 못했습니다.',
  PROVIDER_TIMEOUT: '영상 생성이 제한 시간 안에 끝나지 않았습니다.',
  INVALID_VIDEO_OUTPUT: '영상 결과 형식을 확인할 수 없습니다.',
}
type Video = { id: string; status: string; aspect: string; errorCode: string | null; createdAt: string; expiresAt: string | null }

export function PromptVideos({ accountId }: { accountId: string }) {
  const [page, setPage] = useState(0)
  const [prompt, setPrompt] = useState('')
  const [consent, setConsent] = useState(false)
  const client = useQueryClient()
  const key = ['prompt-videos', accountId]
  const videos = useQuery({
    queryKey: [...key, page],
    queryFn: async () => (await api.get<{ enabled: boolean; items: Video[]; hasMore: boolean }>(path, { params: { page } })).data,
    refetchInterval: (query) => query.state.data?.items.some((item) => active.includes(item.status)) ? 2500 : false,
  })
  const create = useMutation({
    mutationFn: (aspect: FormDataEntryValue | null) => api.post(path, { prompt, aspect, consent }),
    onSuccess: () => {
      setPrompt('')
      setConsent(false)
      setPage(0)
      void client.invalidateQueries({ queryKey: key })
    },
  })
  const download = useMutation({
    mutationFn: async (id: string) => {
      const { data } = await api.get<Blob>(path + '/' + id + '/download', { responseType: 'blob', timeout: 120_000 })
      const url = URL.createObjectURL(data)
      const link = document.createElement('a')
      link.href = url
      link.download = 'short-' + id + '.mp4'
      link.click()
      setTimeout(() => URL.revokeObjectURL(url), 1000)
    },
  })

  return <section className="panel project-section shorts-form">
    <h2>프롬프트로 영상 만들기</h2>
    <p className="intro">장면과 움직임을 입력하면 Google Veo가 약 8초짜리 MP4를 생성합니다.</p>
    {videos.data && !videos.data.enabled && <Notice>영상 생성에 필요한 서버 설정이 완료되지 않았습니다.</Notice>}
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
      <label className="shorts-check"><input type="checkbox" checked={consent} onChange={(event) => setConsent(event.target.checked)} />
        프롬프트를 Google에 보내고 월 AI 예산에서 요청 비용을 예약하는 데 동의합니다.
      </label>
      <button className="button primary" disabled={!consent || !prompt.trim() || create.isPending ||
        !!videos.data?.items.some((item) => active.includes(item.status))}>프롬프트 영상 생성</button>
    </form>}
    <Notice>{videos.error && errorMessage(videos.error)}</Notice>
    <Notice>{create.error && errorMessage(create.error)}</Notice>
    <Notice>{download.error && errorMessage(download.error)}</Notice>
    {!!videos.data?.items.length && <ul className="job-list">{videos.data.items.map((item) => <li key={item.id}>
      <div><strong>{statuses[item.status] ?? item.status}</strong><small>{item.aspect} · {dateText(item.createdAt)}</small></div>
      {item.errorCode && <Notice>{errors[item.errorCode]}</Notice>}
      {item.status === 'COMPLETED' && item.expiresAt && Date.parse(item.expiresAt) > Date.now() &&
        <button className="button outline" type="button" disabled={download.isPending} onClick={() => download.mutate(item.id)}>MP4 다운로드</button>}
    </li>)}</ul>}
    <Pager page={page} change={setPage} more={!!videos.data?.hasMore} />
  </section>
}
