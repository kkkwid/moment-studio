import { useState } from 'react'
import { useMutation } from '@tanstack/react-query'
import { api, errorMessage } from './api'
import type { Plan, Source } from './Editor'
import { Field, Notice } from './ui'

type Suggestion = { title: string; durationMs: number; durationReason: string; plan: Plan; omissions: { sourceId: string; reason: string }[] }
const styles = { TRAVEL: '차분한 여행', HIGHLIGHTS: '빠른 하이라이트', MONO: '흑백 기록' }

export function EditSuggestion({ path, plan, sources, max, disabled, apply }: {
  path: string; plan: Plan; sources: Source[]; max: number; disabled: boolean; apply: (plan: Plan) => void
}) {
  const [style, setStyle] = useState('TRAVEL')
  const [selection, setSelection] = useState('INCLUDE_ALL')
  const [seconds, setSeconds] = useState('')
  const duration = seconds === '' ? null : Number(seconds)
  const valid = duration === null || (Number.isInteger(duration) && duration >= 1 && duration <= max)
  const proposal = useMutation({
    mutationFn: async () => (await api.post<Suggestion>(path + '/edit-plan/suggest-template', {
      style, selection, seconds: duration, aspect: plan.aspect, quality: plan.quality,
    })).data,
  })
  const suggested = proposal.data
  const labels = new Map(sources.map(({ id, label }) => [id, label]))

  return <fieldset className="panel project-section editor-options editor-proposal" disabled={disabled || proposal.isPending}>
    <legend>템플릿 자동 편집</legend>
    <div className="editor-fields">
      <label className="field">추천 스타일<select value={style} onChange={(event) => { setStyle(event.target.value); proposal.reset() }}>
        {Object.entries(styles).map(([key, label]) => <option key={key} value={key}>{label}</option>)}
      </select></label>
      <label className="field">원본 사용<select value={selection}
        onChange={(event) => { setSelection(event.target.value); proposal.reset() }}>
        <option value="INCLUDE_ALL">모든 원본 사용</option><option value="CURATED">목록에서 균등하게 선택</option>
      </select></label>
      <Field label="목표 길이 (초)" type="number" min={1} max={max} placeholder="자동" value={seconds}
        onChange={(event) => { setSeconds(event.target.value); proposal.reset() }} />
    </div>
    <div className="video-actions">
      <button className="button outline" type="button" disabled={!sources.length || !valid} onClick={() => proposal.mutate()}>
        {proposal.isPending ? '제안 만드는 중…' : '편집 제안 만들기'}
      </button>
    </div>
    {!valid && <Notice>목표 길이는 1~{max}초 사이의 정수로 입력해 주세요.</Notice>}
    <Notice>{proposal.error && errorMessage(proposal.error)}</Notice>
    {suggested && <section aria-label="편집 제안">
      <h2>{suggested.title} · {suggested.plan.scenes.length}장면 · {suggested.durationMs / 1000}초</h2>
      <p className="intro">{suggested.durationReason}</p>
      <details className="upload-log"><summary>제안 장면 및 제외 원본 {suggested.omissions.length}개</summary>
        <ul>
          {suggested.plan.scenes.map((scene, index) => <li key={scene.sourceId}>
            {index + 1}. {labels.get(scene.sourceId) ?? '원본'} · {scene.length / 10}초
          </li>)}
          {suggested.omissions.map((omission) => <li key={omission.sourceId}>제외 · {labels.get(omission.sourceId) ?? '원본'}</li>)}
        </ul>
      </details>
      <p className="intro">적용하면 현재 타임라인을 교체합니다. 적용한 뒤 편집 내용을 저장할 수 있습니다.</p>
      <div className="video-actions"><button className="button primary" type="button" onClick={() => {
        apply({ ...suggested.plan, aspect: plan.aspect, quality: plan.quality })
        proposal.reset()
      }}>타임라인에 적용</button></div>
    </section>}
  </fieldset>
}
