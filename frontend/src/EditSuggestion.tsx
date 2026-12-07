import { useState } from 'react'
import { useMutation } from '@tanstack/react-query'
import { api, errorMessage } from './api'
import type { Plan, Source } from './Editor'
import { Notice } from './ui'

type AiResult = { origin: 'TEMPLATE' | 'OPENAI'; reason: string | null; analyzedFrames: number; suggestion: Suggestion }
type Suggestion = { title: string; durationMs: number; durationReason: string; plan: Plan; omissions: { sourceId: string; reason: string }[] }
const styles = { TRAVEL: '차분한 여행', HIGHLIGHTS: '빠른 하이라이트', MONO: '흑백 기록' }

export function EditSuggestion({ path, plan, sources, disabled, apply }: {
  path: string; plan: Plan; sources: Source[]; disabled: boolean; apply: (plan: Plan) => void
}) {
  const [style, setStyle] = useState('TRAVEL')
  const [selection, setSelection] = useState('INCLUDE_ALL')
  const [withAi, setWithAi] = useState(false)
  const [instruction, setInstruction] = useState('')
  const [consent, setConsent] = useState(false)
  const [includeFrames, setIncludeFrames] = useState(false)
  const [frameConsent, setFrameConsent] = useState(false)
  const proposal = useMutation({
    mutationFn: async (): Promise<AiResult> => {
      const options = { style, selection, aspect: plan.aspect, quality: plan.quality }
      if (withAi) return (await api.post<AiResult>(path + '/edit-plan/suggest-ai',
        { ...options, instruction, consent, includeFrames, frameConsent }, { timeout: 30_000 })).data
      const suggestion = (await api.post<Suggestion>(path + '/edit-plan/suggest-template', options)).data
      return { origin: 'TEMPLATE', reason: null, analyzedFrames: 0, suggestion }
    },
  })
  const suggested = proposal.data?.suggestion
  const sourcesById = new Map(sources.map((source) => [source.id, source]))

  return <fieldset className="panel project-section editor-options editor-proposal" disabled={disabled || proposal.isPending}>
    <legend>자동 편집 제안</legend>
    <div className="editor-fields">
      <label className="field">추천 스타일<select value={style} onChange={(event) => { setStyle(event.target.value); proposal.reset() }}>
        {Object.entries(styles).map(([key, label]) => <option key={key} value={key}>{label}</option>)}
      </select></label>
      <label className="field">원본 사용<select value={selection}
        onChange={(event) => { setSelection(event.target.value); proposal.reset() }}>
        <option value="INCLUDE_ALL">모든 원본 사용</option><option value="CURATED">일부 원본 선택</option>
      </select></label>
    </div>
    <label className="shorts-check"><input type="checkbox" checked={withAi}
      onChange={(event) => {
        setWithAi(event.target.checked)
        setConsent(false)
        setIncludeFrames(false)
        setFrameConsent(false)
        proposal.reset()
      }} /> OpenAI 제안 사용</label>
    {withAi && <>
      <label className="field">편집 요청<textarea value={instruction} maxLength={500} rows={2}
        onChange={(event) => { setInstruction(event.target.value); proposal.reset() }} /></label>
      <label className="shorts-check"><input type="checkbox" checked={consent}
        onChange={(event) => { setConsent(event.target.checked); proposal.reset() }} />
        편집 요청과 원본 식별자·종류·재생 시간을 OpenAI에 보내는 데 동의합니다.
      </label>
      <label className="shorts-check"><input type="checkbox" checked={includeFrames} onChange={(event) => {
        setIncludeFrames(event.target.checked)
        setFrameConsent(false)
        proposal.reset()
      }} /> 사진과 동영상 대표 프레임 분석</label>
      {includeFrames && <>
        <p className="intro">최대 8장의 축소 이미지가 전송됩니다. 20초 이상 동영상은 여러 시점을 비교해 다른 장면을 우선 고릅니다.</p>
        <label className="shorts-check"><input type="checkbox" checked={frameConsent}
          onChange={(event) => { setFrameConsent(event.target.checked); proposal.reset() }} />
          축소한 사진과 동영상 대표 프레임을 OpenAI에 보내는 데 동의합니다.
        </label>
      </>}
    </>}
    <div className="video-actions">
      <button className="button outline" type="button" disabled={!sources.length || (withAi && (!consent || (includeFrames && !frameConsent)))} onClick={() => proposal.mutate()}>
        {proposal.isPending ? '제안 만드는 중…' : '편집 제안 만들기'}
      </button>
    </div>
    <Notice>{proposal.data?.reason}</Notice>
    <Notice>{proposal.error && errorMessage(proposal.error)}</Notice>
    {suggested && <section aria-label="편집 제안">
      <h2>{proposal.data?.origin === 'OPENAI' && 'AI 제안 · '}{suggested.title} · {suggested.plan.scenes.length}장면 · {suggested.durationMs / 1000}초</h2>
      <p className="intro">{suggested.durationReason}</p>
      {!!proposal.data?.analyzedFrames && <p className="intro">대표 프레임 {proposal.data.analyzedFrames}장 참고</p>}
      <details className="upload-log"><summary>제안 장면 및 제외 원본 {suggested.omissions.length}개</summary>
        <ul>
          {suggested.plan.scenes.map((scene, index) => {
            const source = sourcesById.get(scene.sourceId)
            return <li key={scene.sourceId + index}>
              {index + 1}. {source?.label ?? '원본'} · {scene.length / 10}초
              {source?.durationMs != null && <> · 원본 {scene.start / 10}–{(scene.start + scene.length) / 10}초</>}
            </li>
          })}
          {suggested.omissions.map((omission) => <li key={omission.sourceId}>
            제외 · {sourcesById.get(omission.sourceId)?.label ?? '원본'} · {omission.reason}
          </li>)}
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
