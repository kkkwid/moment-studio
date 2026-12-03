import type { FormEvent } from 'react'
import { ArrowLeft, Gauge } from 'lucide-react'
import { Link, useParams } from 'react-router-dom'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { api, errorMessage } from './api'
import { Field, Notice } from './ui'

const settings = [
  { name: 'maxFiles', label: '프로젝트 최대 사진 수', factor: 1 },
  { name: 'maxUploadBytes', label: '프로젝트 업로드 용량 (MB)', factor: 1_000_000 },
  { name: 'maxDurationSeconds', label: '최대 영상 길이 (초)', factor: 1 },
  { name: 'dailyRenders', label: '일일 영상 생성 횟수', factor: 1 },
  { name: 'monthlyRenders', label: '월간 영상 생성 횟수', factor: 1 },
  { name: 'maxStorageBytes', label: '계정 저장 공간 (MB)', factor: 1_000_000 },
] as const
type Limits = Record<typeof settings[number]['name'], number | null>
type Policy = { administratorExemption: boolean; limits: Limits | null }

export function useVideoPolicy(accountId: string) {
  return useQuery({ queryKey: ['video-policy', accountId], queryFn: async () => (await api.get<Policy>('/users/me/policy')).data })
}

export function AccountVideoPolicy({ accountId }: { accountId: string }) {
  const policy = useVideoPolicy(accountId)
  const usage = useQuery({ queryKey: ['usage', accountId], queryFn: async () => (await api.get<{
    storageBytes: number; dailyRenders: number; monthlyRenders: number
  }>('/users/me/usage')).data })
  return <section className="panel project-section account-video-policy">
    <h2><Gauge size={18} /> 영상 이용 한도</h2>
    <Notice>{policy.error && errorMessage(policy.error)}</Notice>
    <Notice>{usage.error && errorMessage(usage.error)}</Notice>
    {policy.data?.administratorExemption && <p className="intro">관리자는 일반 회원 이용 한도가 면제됩니다. 서버 안전 한도는 적용됩니다.</p>}
    {policy.data?.limits && <dl className="policy-list">{settings.map(({ name, label, factor }) =>
      <div key={name}><dt>{label}</dt><dd>{((policy.data?.limits?.[name] ?? 0) / factor).toLocaleString('ko-KR')}</dd></div>)}</dl>}
    {usage.data && <p className="intro">오늘 {usage.data.dailyRenders}회 · 이번 달 {usage.data.monthlyRenders}회 · 저장 공간 {(usage.data.storageBytes / 1_000_000).toFixed(2)} MB 사용 중</p>}
  </section>
}

export function AdminVideoPolicy({ accountId }: { accountId: string }) {
  const { id } = useParams()
  const endpoint = id ? '/admin/users/' + id + '/quota' : '/admin/policies/video'
  const client = useQueryClient()
  const query = useQuery({ queryKey: ['admin-video-policy', accountId, id],
    queryFn: async () => (await api.get<Limits>(endpoint)).data })
  const write = useMutation({ mutationFn: async (limits: Limits) => (await api.put<Limits>(endpoint, limits)).data,
    onSuccess: (result) => {
      client.setQueryData(['admin-video-policy', accountId, id], result)
      void client.invalidateQueries({ queryKey: ['video-policy'] })
    } })
  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const form = new FormData(event.currentTarget)
    const items = settings.map(({ name, factor }) => {
      const value = String(form.get(name)).trim()
      return [name, value === '' ? null : Math.round(Number(value) * factor)]
    })
    write.mutate(Object.fromEntries(items) as Limits)
  }
  return <main className="workspace-main narrow">
    <Link className="back-link" to={id ? '/admin/members' : '/admin'}><ArrowLeft size={16} /> {id ? '회원 관리' : '대시보드'}</Link>
    <div className="page-heading"><h1>{id ? '회원별 영상 이용 한도' : '기본 영상 이용 정책'}</h1></div>
    <p className="intro">{id ? '비워 둔 항목에는 기본 이용 정책이 적용됩니다.' : '기본 한도는 일반 회원에게 적용됩니다.'}</p>
    <Notice>{query.error && errorMessage(query.error)}</Notice>
    {query.isPending && <p role="status">정책을 불러오는 중…</p>}
    {query.data && <form className="panel project-section video-form" onSubmit={submit} key={endpoint}>
      {settings.map(({ name, label, factor }) => <Field key={name} label={label} type="number" name={name}
        min={1 / factor} max={factor === 1 ? 2147483647 : 9007199254} step={1 / factor}
        defaultValue={query.data?.[name] == null ? '' : query.data[name] / factor} required={!id} />)}
      <Notice>{write.error && errorMessage(write.error)}</Notice>
      <Notice good>{write.isSuccess && '이용 한도를 저장했습니다.'}</Notice>
      <button className="button primary" disabled={write.isPending}>이용 한도 저장</button>
    </form>}
  </main>
}
