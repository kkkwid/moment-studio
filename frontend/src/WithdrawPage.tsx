import { useMutation } from '@tanstack/react-query'
import { Link } from 'react-router-dom'
import { ArrowLeft } from 'lucide-react'
import { errorMessage, withdrawAccount } from './api'
import { Field, Notice } from './ui'

export function WithdrawPage() {
  const withdrawal = useMutation({ mutationFn: withdrawAccount })
  return <main className="workspace-main narrow">
    <Link className="back-link" to="/account"><ArrowLeft size={16} /> 내 계정</Link>
    <div className="page-heading"><h1>회원 탈퇴</h1></div>
    <form className="panel project-section shorts-form" onSubmit={(event) => {
      event.preventDefault()
      withdrawal.mutate(String(new FormData(event.currentTarget).get('password')))
    }}>
      <p>탈퇴하면 모든 기기에서 로그아웃됩니다. 프로젝트의 원본과 생성한 영상은 정리되며 복구할 수 없습니다.</p>
      <Field label="현재 비밀번호" name="password" type="password" maxLength={72} autoComplete="current-password"
        required disabled={withdrawal.isPending} />
      <label className="shorts-check"><input type="checkbox" required disabled={withdrawal.isPending} />
        계정과 프로젝트를 삭제하는 데 동의합니다.
      </label>
      <Notice>{withdrawal.error && errorMessage(withdrawal.error)}</Notice>
      <button className="button primary" disabled={withdrawal.isPending}>탈퇴 확정</button>
    </form>
  </main>
}
