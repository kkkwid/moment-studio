import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Link } from 'react-router-dom'
import { api, errorMessage } from './api'
import { Pager } from './Projects'
import { Notice, dateText } from './ui'

const path = '/admin/media-reviews'
const statusLabels = { PENDING: '검토 대기', APPROVED: '재등록 승인', REJECTED: '차단 유지', USED: '승인 사용 완료' }
const categoryLabels: Record<string, string> = {
  sexual: '성적 콘텐츠', 'sexual/minors': '미성년자 성적 콘텐츠', illicit: '불법 행위 관련',
  'illicit/violent': '폭력적 불법 행위 관련', 'violence/graphic': '잔혹한 폭력',
}
type Entry = { id: string; projectId: string; ownerId: string; category: string; status: keyof typeof statusLabels; createdAt: string; reason: string | null }

export function MediaReviewPage({ accountId }: { accountId: string }) {
  const [page, setPage] = useState(0)
  const client = useQueryClient()
  const key = ['media-reviews', accountId]
  const records = useQuery({ queryKey: [...key, page],
    queryFn: async () => (await api.get<{ items: Entry[]; hasMore: boolean }>(path, { params: { page } })).data })
  const decision = useMutation({
    mutationFn: ({ id, approve, reason }: { id: string; approve: boolean; reason: string }) =>
      api.post(path + '/' + id + '/decision', { approve, reason }),
    onSuccess: () => client.invalidateQueries({ queryKey: key }),
  })
  return <main className="workspace-main">
    <Link className="back-link" to="/admin">관리자</Link>
    <div className="page-heading"><h1>콘텐츠 재검토</h1></div>
    <p className="intro">차단된 원본은 보관하지 않습니다. 원본을 별도로 확인한 경우에만 재등록을 승인하세요. 승인은 7일 동안 같은 파일에 한 번 적용됩니다.</p>
    <Notice>{records.error && errorMessage(records.error)}</Notice>
    <Notice>{decision.error && errorMessage(decision.error)}</Notice>
    {records.isPending && <p role="status">검사 기록을 불러오는 중입니다.</p>}
    {records.data?.items.length === 0 && <p className="intro">재검토할 검사 기록이 없습니다.</p>}
    {records.data?.items.map((entry) => <section className="panel project-section shorts-form" key={entry.id}>
      <h2>{categoryLabels[entry.category] ?? entry.category} · {statusLabels[entry.status]}</h2>
      <p className="intro">재검토 번호 {entry.id} · {dateText(entry.createdAt)}</p>
      <p className="intro">프로젝트 {entry.projectId} · 회원 {entry.ownerId}</p>
      {entry.reason && <p>{entry.reason}</p>}
      {entry.status === 'PENDING' && <form className="shorts-form" onSubmit={(event) => {
        event.preventDefault()
        const values = new FormData(event.currentTarget, (event.nativeEvent as SubmitEvent).submitter)
        decision.mutate({ id: entry.id, approve: values.get('action') === 'approve', reason: String(values.get('reason')).trim() })
      }}>
        <label className="field">검토 사유<textarea name="reason" maxLength={300} rows={2} required /></label>
        <div className="video-actions">
          <button className="button outline" name="action" value="reject" disabled={decision.isPending}>차단 유지</button>
          <button className="button primary" name="action" value="approve" disabled={decision.isPending}>재등록 승인</button>
        </div>
      </form>}
    </section>)}
    <Pager page={page} change={setPage} more={!!records.data?.hasMore} />
  </main>
}
