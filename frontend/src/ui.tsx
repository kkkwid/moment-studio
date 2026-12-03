import { Aperture, Eye, EyeOff, Moon, Sun } from 'lucide-react'
import { useId, useState } from 'react'
import type { ComponentProps, ReactNode } from 'react'
import { Link } from 'react-router-dom'
import type { Status } from './api'

export const statusText: Record<Status, string> = {
  PENDING: '승인 대기', APPROVED: '승인 완료', REJECTED: '가입 반려', SUSPENDED: '이용 정지', WITHDRAWN: '탈퇴',
}

export const dateText = (date: string | null) => date ? new Intl.DateTimeFormat('ko-KR', {
  dateStyle: 'medium', timeStyle: 'short', timeZone: 'Asia/Seoul',
}).format(new Date(date)) : '—'

export function Brand() {
  return <Link className="brand" to="/" aria-label="Moment Studio 홈"><span className="brand-icon"><Aperture size={20} /></span>Moment<span>Studio</span></Link>
}

export function ThemeButton() {
  const [dark, setDark] = useState(() => localStorage.getItem('moment-theme') !== 'light')
  document.documentElement.dataset.theme = dark ? 'dark' : 'light'
  return <button className="icon-button" type="button" title={dark ? '라이트 모드' : '다크 모드'}
    aria-label={dark ? '라이트 모드' : '다크 모드'} onClick={() => {
      localStorage.setItem('moment-theme', dark ? 'light' : 'dark')
      setDark(!dark)
    }}>{dark ? <Sun size={19} /> : <Moon size={19} />}</button>
}

export function Field({ label, end, type, ...input }: ComponentProps<'input'> & { label: string; end?: ReactNode }) {
  const id = useId()
  const [visible, setVisible] = useState(false)
  return <div className="field"><label htmlFor={id}>{label}</label><div className="input-row">
    <input id={id} type={type === 'password' && visible ? 'text' : type} {...input} />
    {type === 'password' && <button type="button" className="input-icon" onClick={() => setVisible(!visible)}
      aria-label={visible ? '비밀번호 숨기기' : '비밀번호 표시'}>{visible ? <EyeOff size={18} /> : <Eye size={18} />}</button>}
    {end}
  </div></div>
}

export function Notice({ children, good = false }: { children?: ReactNode; good?: boolean }) {
  return children ? <p role={good ? 'status' : 'alert'} className={`notice ${good ? 'good' : ''}`}>{children}</p> : null
}

export function StatusPill({ status }: { status: Status }) {
  return <span className={`pill status-${status.toLowerCase()}`}>{statusText[status]}</span>
}
