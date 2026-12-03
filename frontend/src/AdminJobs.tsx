import { useState } from 'react'
import type { FormEvent } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { ArrowLeft } from 'lucide-react'
import { Link } from 'react-router-dom'
import { api, errorMessage } from './api'
import { Pager } from './Projects'
import { dateText, Field, Notice } from './ui'

const endpoint = '/admin/video-jobs'
const statuses = { QUEUED: '대기 중', RENDERING: '생성 중', COMPLETED: '생성 완료', FAILED: '생성 실패', CANCELLED: '취소됨' }
const kinds = { PROJECT: '일반 영상', SHORTS: '숏폼' }
type Status = keyof typeof statuses
type Kind = keyof typeof kinds
type Job = {
  id: string; status: Status; createdAt: string; startedAt: string | null; finishedAt: string | null
  processedPhotos: number; totalPhotos: number; durationMs: number; errorCode: string | null
}
type Entry = { ownerId: string; loginId: string; kind: Kind; job: Job }
type Filters = { status?: string; kind?: string; owner?: string }

export function AdminJobs({ accountId }: { accountId: string }) {
  const [page, setPage] = useState(0)
  const [filters, setFilters] = useState<Filters>({})
  const [owner, setOwner] = useState('')
  const client = useQueryClient()
  const key = ['admin-video-jobs', accountId]
  const list = useQuery({
    queryKey: [...key, filters, page],
    queryFn: async () => (await api.get<{ items: Entry[]; hasMore: boolean }>(endpoint, { params: { ...filters, page } })).data,
    refetchInterval: 3000,
  })
  const action = useMutation({
    mutationFn: async ({ id, method }: { id: string; method: 'cancel' | 'retry' }) => api.post(endpoint + '/' + id + '/' + method),
    onSettled: () => client.invalidateQueries({ queryKey: key }),
  })

  function search(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const form = new FormData(event.currentTarget)
    setFilters({ owner: owner.trim() || undefined, status: String(form.get('status') || '') || undefined,
      kind: String(form.get('kind') || '') || undefined })
    setPage(0)
  }

  return <main className="workspace-main">
    <Link className="back-link" to="/admin"><ArrowLeft size={16} /> 관리자</Link>
    <div className="page-heading"><h1>영상 작업 관리</h1></div>
    <form className="panel project-section" onSubmit={search}>
      <div className="editor-fields">
        <label className="field"><span>작업 상태</span><select name="status">
          <option value="">전체 상태</option>
          {Object.entries(statuses).map(([value, label]) => <option key={value} value={value}>{label}</option>)}
        </select></label>
        <label className="field"><span>작업 종류</span><select name="kind">
          <option value="">전체 종류</option>
          {Object.entries(kinds).map(([value, label]) => <option key={value} value={value}>{label}</option>)}
        </select></label>
        <Field label="회원 번호 (UUID)" value={owner} onChange={(event) => setOwner(event.target.value.trim())}
          pattern="[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}" />
      </div>
      <button className="button primary small">조회</button>
    </form>
    <Notice>{(list.error || action.error) && errorMessage(list.error || action.error)}</Notice>
    {action.isSuccess && <Notice good>작업 상태를 변경했습니다.</Notice>}
    {list.isPending && <p className="table-state" role="status">영상 작업을 불러오는 중…</p>}
    {list.data?.items.length === 0 && <p className="table-state">조건에 맞는 영상 작업이 없습니다.</p>}
    {!!list.data?.items.length && <section className="panel project-section">
      <div className="table-scroll">
        <table>
          <thead><tr><th scope="col">회원</th><th scope="col">종류</th><th scope="col">상태 및 진행</th>
            <th scope="col">등록</th><th scope="col">시작</th><th scope="col">종료</th><th scope="col">처리 시간</th><th scope="col">관리</th></tr></thead>
          <tbody>{list.data.items.map(({ ownerId, loginId, kind, job }) => <tr key={job.id}>
            <td><button type="button" className="button outline small" title={ownerId} onClick={() => {
              setOwner(ownerId)
              setFilters({ ...filters, owner: ownerId })
              setPage(0)
            }}>{loginId}</button></td>
            <td>{kinds[kind]}<br />{job.durationMs / 1000}초</td>
            <td><strong>{statuses[job.status]}</strong><br />{job.processedPhotos} / {job.totalPhotos}
              {job.errorCode && <><br />{job.errorCode}</>}</td>
            <td>{dateText(job.createdAt)}</td><td>{job.startedAt ? dateText(job.startedAt) : '—'}</td>
            <td>{job.finishedAt ? dateText(job.finishedAt) : '—'}</td>
            <td>{job.startedAt && job.finishedAt ?
              ((Date.parse(job.finishedAt) - Date.parse(job.startedAt)) / 1000).toFixed(1) + '초' : '—'}</td>
            <td>{(job.status === 'QUEUED' || job.status === 'RENDERING') &&
              <button className="button outline small" disabled={action.isPending} onClick={() => {
                if (window.confirm('이 영상 작업을 취소할까요?')) action.mutate({ id: job.id, method: 'cancel' })
              }}>작업 취소</button>}
            {(job.status === 'FAILED' || job.status === 'CANCELLED') &&
              <button className="button outline small" disabled={action.isPending}
                onClick={() => action.mutate({ id: job.id, method: 'retry' })}>다시 생성</button>}</td>
          </tr>)}</tbody>
        </table>
      </div>
      <Pager page={page} more={list.data.hasMore} change={setPage} />
    </section>}
  </main>
}
