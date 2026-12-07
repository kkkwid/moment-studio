import { useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { api, errorMessage } from './api'
import { Notice } from './ui'

export function useMediaModeration(accountId: string) {
  const [consent, setConsent] = useState(false)
  const policy = useQuery({
    queryKey: ['media-moderation', accountId],
    queryFn: async () => (await api.get<{ enabled: boolean }>('/users/me/media-moderation')).data,
  })
  return { policy, consent, setConsent, canUpload: !!policy.data && (!policy.data.enabled || consent) }
}

export function MediaModerationConsent({ moderation, busy }: {
  moderation: ReturnType<typeof useMediaModeration>; busy: boolean
}) {
  const { policy, consent, setConsent } = moderation
  if (policy.error) return <Notice>{errorMessage(policy.error)}</Notice>
  if (!policy.data) return <p className="intro" role="status">원본 검사 정책을 확인하는 중입니다.</p>
  if (!policy.data.enabled) return null
  return <label className="shorts-check">
    <input type="checkbox" checked={consent} disabled={busy}
      onChange={(event) => setConsent(event.target.checked)} />
    업로드 검사를 위해 파일명과 축소 이미지(동영상 최대 5장)를 OpenAI에 보내는 데 동의합니다.
  </label>
}
