import { useEffect, useState, useSyncExternalStore } from 'react'
import { Navigate, Route, Routes } from 'react-router-dom'
import { getSession, refreshSession, subscribe } from './api'
import { AuthLayout, LegalPage, LoginPage, PasswordPage, SignupPage } from './AuthPages'
import { Workspace } from './Workspace'
import { Notice } from './ui'

export default function App() {
  const session = useSyncExternalStore(subscribe, getSession)
  const [state, setState] = useState<'loading' | 'ready' | 'offline'>('loading')

  useEffect(() => {
    if (state !== 'loading') return
    let mounted = true
    refreshSession().then(() => {
      if (mounted) setState('ready')
    }).catch(() => {
      if (mounted) setState('offline')
    })
    return () => { mounted = false }
  }, [state])

  if (state === 'loading') return <div className="center-state" role="status">계정 확인 중…</div>
  if (state === 'offline') return <AuthLayout><div className="auth-form">
    <Notice>서버에 연결할 수 없습니다.</Notice>
    <button className="button primary" onClick={() => setState('loading')}>다시 시도</button>
  </div></AuthLayout>

  if (session?.user.passwordChangeRequired) {
    return <AuthLayout><Routes>
      <Route path="/change-password" element={<PasswordPage required />} />
      <Route path="*" element={<Navigate to="/change-password" replace />} />
    </Routes></AuthLayout>
  }

  if (session) return <Workspace key={session.user.id} account={session.user} />

  return <AuthLayout><Routes>
    <Route path="/login" element={<LoginPage />} />
    <Route path="/signup" element={<SignupPage />} />
    <Route path="/terms" element={<LegalPage privacy={false} />} />
    <Route path="/privacy" element={<LegalPage privacy />} />
    <Route path="*" element={<Navigate to="/login" replace />} />
  </Routes></AuthLayout>
}
