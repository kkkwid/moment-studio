import { ArrowLeft, ChevronLeft, ChevronRight, Search, X } from 'lucide-react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useEffect, useRef, useState } from 'react'
import type { FormEvent } from 'react'
import { Link, useSearchParams } from 'react-router-dom'
import { api, errorMessage } from './api'
import type { Account, Role, Status } from './api'
import { dateText, Notice, StatusPill, statusText } from './ui'

type Members = { items: Account[]; total: number; page: number; totalPages: number }
type Approval = { id: number; adminId: string; previousStatus: Status; newStatus: Status; reason: string | null; createdAt: string }

const transitions: Record<Status, Status[]> = {
  PENDING: ['APPROVED', 'REJECTED'], APPROVED: ['SUSPENDED'], SUSPENDED: ['APPROVED'], REJECTED: ['APPROVED'], WITHDRAWN: [],
}

export function MembersPage({ accountId }: { accountId: string }) {
  const [params] = useSearchParams()
  const requestedStatus = params.get('status') ?? ''
  const status = Object.keys(statusText).includes(requestedStatus) ? requestedStatus : ''
  return <MemberList key={status} accountId={accountId} initialStatus={status} />
}

function MemberList({ accountId, initialStatus }: { accountId: string; initialStatus: string }) {
  const [page, setPage] = useState(0)
  const [filters, setFilters] = useState({ search: '', status: initialStatus, role: '', from: '', through: '' })
  const [selected, setSelected] = useState<Account | null>(null)
  const list = useQuery({
    queryKey: ['members', accountId, filters, page],
    queryFn: async () => {
      const params = Object.fromEntries(Object.entries(filters).filter(([, value]) => value))
      return (await api.get<Members>('/admin/users', { params: { ...params, page } })).data
    },
  })

  function applyFilters(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const data = new FormData(event.currentTarget)
    setFilters({ search: String(data.get('search')).trim(), status: String(data.get('status')),
      role: String(data.get('role')), from: String(data.get('from')), through: String(data.get('through')) })
    setPage(0)
  }

  return <main className="workspace-main">
    <Link className="back-link" to="/admin"><ArrowLeft size={15} /> 대시보드</Link>
    <div className="page-heading"><div><h1>회원 관리</h1><p className="intro">가입 신청, 접근 상태와 역할을 관리합니다.</p></div></div>
    <section className="panel members">
      <form className="filters" onSubmit={applyFilters}>
        <label className="search-field"><span className="sr-only">회원 검색</span><Search size={18} /><input name="search" placeholder="이름, 아이디, 이메일 검색" maxLength={100} /></label>
        <label><span className="sr-only">회원 상태</span><select name="status" defaultValue={initialStatus}><option value="">전체 상태</option>
          {Object.entries(statusText).map(([key, label]) => <option key={key} value={key}>{label}</option>)}</select></label>
        <label><span className="sr-only">회원 역할</span><select name="role"><option value="">전체 역할</option><option value="ROLE_USER">기본 회원 권한</option><option value="ROLE_ADMIN">관리자</option></select></label>
        <label className="date-filter">가입 시작일<input name="from" type="date" /></label>
        <label className="date-filter">가입 종료일<input name="through" type="date" /></label>
        <button className="button outline">검색</button>
      </form>
      {list.isPending && <p className="table-state" role="status">회원 목록을 불러오는 중…</p>}
      {list.error && <Notice>{errorMessage(list.error)}</Notice>}
      {list.data && (list.data.items.length ? <div className="table-scroll"><table>
        <thead><tr><th>회원</th><th>상태</th><th>역할</th><th>가입일</th><th><span className="sr-only">상세 보기</span></th></tr></thead>
        <tbody>{list.data.items.map((member) => <tr key={member.id}>
          <td><strong>{member.name}</strong><small>{member.loginId} · {member.email}</small></td>
          <td><StatusPill status={member.status} /></td><td>{member.roles.includes('ROLE_ADMIN') ? '관리자' : '일반 회원'}</td>
          <td>{dateText(member.createdAt)}</td><td><button className="button outline small" onClick={() => setSelected(member)} aria-label={member.loginId + ' 관리'}>관리</button></td>
        </tr>)}</tbody>
      </table></div> : <p className="table-state">조건에 해당하는 회원이 없습니다.</p>)}
      {list.data && <div className="table-footer"><span>전체 {list.data.total}명</span>
        <div><button className="icon-button" disabled={page === 0} onClick={() => setPage(page - 1)} aria-label="이전 페이지"><ChevronLeft size={19} /></button>
          <span>{page + 1} / {Math.max(1, list.data.totalPages)}</span>
          <button className="icon-button" disabled={page + 1 >= list.data.totalPages} onClick={() => setPage(page + 1)} aria-label="다음 페이지"><ChevronRight size={19} /></button></div></div>}
    </section>
    {selected && <MemberDialog key={selected.id} initial={selected} accountId={accountId} close={() => setSelected(null)} />}
  </main>
}

function MemberDialog({ initial, accountId, close }: { initial: Account; accountId: string; close: () => void }) {
  const [member, setMember] = useState(initial)
  const [action, setAction] = useState<Status | ''>('')
  const [reason, setReason] = useState('')
  const [message, setMessage] = useState('')
  const [editRoles, setEditRoles] = useState(false)
  const [isAdmin, setIsAdmin] = useState(initial.roles.includes('ROLE_ADMIN'))
  const modal = useRef<HTMLDialogElement>(null)
  const client = useQueryClient()

  useEffect(() => {
    const dialog = modal.current!
    dialog.showModal()
    return () => dialog.close()
  }, [])

  const history = useQuery({
    queryKey: ['approvals', accountId, member.id],
    queryFn: async () => (await api.get<Approval[]>(`/admin/users/${member.id}/approval-logs`)).data,
  })

  const save = useMutation({
    mutationFn: async (update: { status: Status; reason: string } | { roles: Role[] }) => {
      const path = `/admin/users/${member.id}`
      const response = 'roles' in update ? await api.put<Account>(path + '/roles', update)
        : await api.patch<Account>(path + '/status', update)
      return response.data
    },
    onSuccess: (updated) => {
      setMember(updated)
      setIsAdmin(updated.roles.includes('ROLE_ADMIN'))
      setAction('')
      setReason('')
      setEditRoles(false)
      setMessage('회원 정보가 업데이트되었습니다.')
      void client.invalidateQueries({ queryKey: ['members', accountId] })
      void client.invalidateQueries({ queryKey: ['admin-summary', accountId] })
      void client.invalidateQueries({ queryKey: ['approvals', accountId, updated.id] })
    },
  })

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    setMessage('')
    if (editRoles) {
      save.mutate({ roles: isAdmin ? ['ROLE_USER', 'ROLE_ADMIN'] : ['ROLE_USER'] })
    } else if (action) {
      save.mutate({ status: action, reason })
    }
  }

  return <dialog ref={modal} className="member-dialog panel" aria-labelledby="member-title"
    onCancel={(event) => { event.preventDefault(); if (!save.isPending) close() }}>
    <header><div><p>{member.loginId}</p><h2 id="member-title">{member.name}</h2></div>
      <button className="icon-button" disabled={save.isPending} onClick={close} aria-label="닫기"><X size={21} /></button></header>
    <div className="member-meta"><StatusPill status={member.status} /><span>{member.email}</span></div>
    <dl><div><dt>회원번호</dt><dd>{member.id}</dd></div><div><dt>승인일</dt><dd>{dateText(member.approvedAt)}</dd></div>
      <div><dt>최근 로그인</dt><dd>{dateText(member.lastLoginAt)}</dd></div></dl>
    <form onSubmit={submit}>
      <div className="member-actions">
        <Link className="button outline" to={'/admin/quotas/' + member.id}>영상 이용 한도</Link>
        {transitions[member.status].map((status) => <button key={status} type="button" disabled={save.isPending}
          aria-pressed={!editRoles && action === status} className="button outline" onClick={() => {
            save.reset(); setMessage(''); setReason(''); setEditRoles(false); setAction(status)
          }}>{status === 'APPROVED' ? (member.status === 'SUSPENDED' ? '이용 재개' : '승인') : statusText[status]}</button>)}
        {member.status === 'APPROVED' && <button type="button" disabled={save.isPending} className="button outline" aria-pressed={editRoles}
          onClick={() => { save.reset(); setMessage(''); setAction(''); setEditRoles(true) }}>역할 변경</button>}
      </div>
      {action && <label className="field">처리 사유<textarea value={reason} onChange={(event) => setReason(event.target.value)}
        required={action === 'REJECTED' || action === 'SUSPENDED'} maxLength={500} rows={2} /></label>}
      {editRoles && <label className="role-checkbox"><input type="checkbox" checked={isAdmin} onChange={(event) => setIsAdmin(event.target.checked)} /> 관리자 권한</label>}
      <Notice>{save.error && errorMessage(save.error)}</Notice><Notice good>{message}</Notice>
      {(action || editRoles) && <button className="button primary" disabled={save.isPending}>{save.isPending ? '저장 중…' : '변경 저장'}</button>}
    </form>
    <section className="history"><h3>승인 및 상태 변경 이력</h3>
      {history.isPending && <p role="status">이력을 불러오는 중…</p>}
      {history.error && <Notice>{errorMessage(history.error)}</Notice>}
      {history.data && (history.data.length ? <ul>{history.data.map((entry) => <li key={entry.id}>
        <strong>{statusText[entry.previousStatus]} → {statusText[entry.newStatus]}</strong>
        <small>{dateText(entry.createdAt)} · 관리자 {entry.adminId}</small>
        {entry.reason && <p>{entry.reason}</p>}
      </li>)}</ul> : <p>처리 이력이 없습니다.</p>)}
    </section>
  </dialog>
}
