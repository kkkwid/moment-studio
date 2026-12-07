import { expect, test } from '@playwright/test'
import type { Page } from '@playwright/test'
import { randomBytes } from 'node:crypto'
import { execFile } from 'node:child_process'
import { mkdir } from 'node:fs/promises'
import { dirname } from 'node:path'
import { fileURLToPath } from 'node:url'
import { promisify } from 'node:util'

async function login(page: Page, loginId: string, password: string) {
  await page.goto('/login')
  await page.getByLabel('아이디', { exact: true }).fill(loginId)
  await page.getByLabel('비밀번호', { exact: true }).fill(password)
  await page.getByRole('button', { name: '로그인', exact: true }).click()
}

test('가입 → 승인 대기 → 관리자 승인 → 로그인과 즉시 정지', async ({ baseURL, browser, page }) => {
  const adminLogin = process.env.MOMENT_BROWSER_ADMIN_LOGIN
  const adminPassword = process.env.MOMENT_BROWSER_ADMIN_PASSWORD
  if (!adminLogin || !adminPassword) throw new Error('테스트 관리자 계정 환경변수가 필요합니다.')

  const member = 'e2e-' + randomBytes(5).toString('hex')
  const password = randomBytes(4).toString('hex')
  await page.goto('/signup')
  await page.getByLabel('아이디', { exact: true }).fill(member)
  await page.getByRole('button', { name: '중복 확인' }).first().click()
  await expect(page.getByText('사용 가능', { exact: true })).toBeVisible()
  await page.getByLabel('이름', { exact: true }).fill('브라우저 테스트')
  await page.getByLabel('이메일', { exact: true }).fill(member + '@example.test')
  await page.getByLabel('비밀번호', { exact: true }).fill(password)
  await page.getByLabel('비밀번호 확인', { exact: true }).fill(password)
  await page.getByRole('checkbox', { name: /이용약관/ }).check()
  await page.getByRole('checkbox', { name: /개인정보/ }).check()
  await page.getByRole('button', { name: '가입 신청' }).click()
  await expect(page.getByRole('status')).toHaveText(/회원가입이 완료되었습니다/)
  await login(page, member, password)
  await expect(page.getByRole('alert')).toHaveText('관리자 승인 대기 중입니다.')

  const other = await browser.newContext({ baseURL })
  try {
    const admin = await other.newPage()
    await login(admin, adminLogin, adminPassword)
    await expect(admin).toHaveURL(/\/(?:change-password)?$/)
    if (new URL(admin.url()).pathname === '/change-password') {
      const later = process.env.MOMENT_BROWSER_ADMIN_NEW_PASSWORD
      if (!later) throw new Error('초기 관리자 비밀번호 변경에 사용할 테스트 값이 필요합니다.')
      await admin.getByLabel('현재 비밀번호', { exact: true }).fill(adminPassword)
      await admin.getByLabel('새 비밀번호', { exact: true }).fill(later)
      await admin.getByLabel('새 비밀번호 확인', { exact: true }).fill(later)
      await admin.getByRole('button', { name: '비밀번호 변경', exact: true }).click()
      await expect(admin).toHaveURL(/\/login$/)
      await login(admin, adminLogin, later)
    }

    await admin.getByRole('link', { name: '관리자', exact: true }).click()
    await admin.getByRole('link', { name: /^승인 대기/ }).click()
    await expect(admin).toHaveURL(/\/admin\/members\?status=PENDING$/)
    await expect(admin.getByLabel('회원 상태')).toHaveValue('PENDING')
    await admin.reload()
    await expect(admin.getByLabel('회원 상태')).toHaveValue('PENDING')
    await expect(admin.getByRole('button', { name: member + ' 관리' })).toBeVisible()
    await admin.getByRole('textbox', { name: '회원 검색' }).fill(member)
    await admin.getByRole('button', { name: '검색', exact: true }).click()
    await admin.getByRole('button', { name: member + ' 관리' }).click()
    const dialog = admin.getByRole('dialog')
    await dialog.getByRole('button', { name: '승인', exact: true }).click()
    await dialog.getByRole('button', { name: '변경 저장' }).click()
    await expect(dialog.getByRole('status')).toHaveText('회원 정보가 업데이트되었습니다.')

    await login(page, member, password)
    await expect(page.getByRole('heading', { name: '브라우저 테스트님, 반갑습니다.' })).toBeVisible()
    await expect(page.getByRole('link', { name: '관리자', exact: true })).toHaveCount(0)
    await page.reload()
    await expect(page.getByRole('heading', { name: '브라우저 테스트님, 반갑습니다.' })).toBeVisible()

    await dialog.getByRole('button', { name: '이용 정지', exact: true }).click()
    await dialog.getByRole('textbox', { name: '처리 사유' }).fill('브라우저 테스트로 상태 변경')
    await dialog.getByRole('button', { name: '변경 저장' }).click()
    await expect(dialog.getByRole('status')).toHaveText('회원 정보가 업데이트되었습니다.')
    await expect(dialog.getByText('승인 완료 → 이용 정지')).toBeVisible()

    await page.reload()
    await expect(page.getByRole('heading', { name: '로그인', exact: true })).toBeVisible()
    await login(page, member, password)
    await expect(page.getByRole('alert')).toHaveText('이용이 정지된 계정입니다.')

    await admin.getByRole('button', { name: '닫기' }).click()
    await admin.getByRole('link', { name: '대시보드', exact: true }).click()
    await admin.getByRole('link', { name: /^승인 완료/ }).click()
    await expect(admin.getByLabel('회원 상태')).toHaveValue('APPROVED')
    await expect(admin.getByRole('button', { name: adminLogin + ' 관리' })).toBeVisible()
    await expect(admin.getByRole('button', { name: member + ' 관리' })).toHaveCount(0)

    await admin.getByRole('link', { name: '대시보드', exact: true }).click()
    await admin.getByRole('link', { name: /^이용 정지/ }).click()
    await expect(admin.getByLabel('회원 상태')).toHaveValue('SUSPENDED')
    await expect(admin.getByRole('button', { name: member + ' 관리' })).toBeVisible()
    await expect(admin.getByRole('button', { name: adminLogin + ' 관리' })).toHaveCount(0)

    await admin.getByRole('link', { name: '대시보드', exact: true }).click()
    await admin.getByRole('link', { name: /^전체 회원/ }).click()
    await expect(admin).toHaveURL(/\/admin\/members$/)
    await expect(admin.getByLabel('회원 상태')).toHaveValue('')
    await expect(admin.getByRole('button', { name: member + ' 관리' })).toBeVisible()
    await expect(admin.getByRole('button', { name: adminLogin + ' 관리' })).toBeVisible()
    await admin.getByRole('button', { name: '로그아웃' }).click()
    await expect(admin.getByRole('heading', { name: '로그인', exact: true })).toBeVisible()
  } finally {
    await other.close()
  }
})

test('390px 모바일 화면에서 폼, 비밀번호 표시, 테마 전환', async ({ page }) => {
  await page.setViewportSize({ width: 390, height: 844 })
  await page.goto('/login')
  await expect(page.getByRole('heading', { name: '로그인', exact: true })).toBeVisible()
  const password = page.getByLabel('비밀번호', { exact: true })
  await page.getByRole('button', { name: '비밀번호 표시' }).click()
  await expect(password).toHaveAttribute('type', 'text')
  await page.getByRole('button', { name: '라이트 모드' }).click()
  await expect(page.locator('html')).toHaveAttribute('data-theme', 'light')
  await page.getByRole('link', { name: '회원가입', exact: true }).click()
  await expect(page.getByRole('heading', { name: '회원가입', exact: true })).toBeVisible()
  expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBe(390)
})

test('파일 선택과 이미지 붙여넣기로 MP4를 만들고 다운로드', async ({ context, page }) => {
  await loginAdministrator(page)
  await context.grantPermissions(['clipboard-read', 'clipboard-write'])
  await page.route('**/users/me/media-moderation', (route) => route.fulfill({ json: { enabled: true } }))

  const title = 'MP4 테스트 ' + randomBytes(5).toString('hex')
  await page.getByRole('link', { name: '프로젝트', exact: true }).click()
  await page.getByLabel('새 프로젝트 이름').fill(title)
  await page.getByRole('button', { name: '프로젝트 만들기' }).click()
  const heading = page.getByRole('heading', { name: title, exact: true })
  await expect(heading).toBeVisible()

  const jpg = await page.evaluate(() => {
    const canvas = document.createElement('canvas')
    canvas.width = 160
    canvas.height = 100
    const context = canvas.getContext('2d')!
    context.fillStyle = '#dd4422'
    context.fillRect(0, 0, 160, 100)
    return canvas.toDataURL('image/jpeg').split(',')[1]
  })
  const picker = page.getByLabel('원본 선택')
  const moderationConsent = page.getByRole('checkbox', { name: /업로드 검사를 위해/ })
  await expect(moderationConsent).toBeVisible()
  await expect(picker).toBeDisabled()
  await moderationConsent.check()
  await expect(picker).toBeEnabled()
  await picker.setInputFiles({ name: 'sunset.jpg', mimeType: 'image/jpeg', buffer: Buffer.from(jpg, 'base64') })
  await expect(page.getByText('sunset.jpg', { exact: true })).toBeVisible()

  const titleInput = page.getByLabel('프로젝트 이름', { exact: true })
  await titleInput.fill('')
  await page.evaluate(() => navigator.clipboard.writeText('이름 붙여넣기'))
  await titleInput.press('ControlOrMeta+V')
  await expect(titleInput).toHaveValue('이름 붙여넣기')

  await heading.click()
  await page.evaluate(async () => {
    const canvas = document.createElement('canvas')
    canvas.width = 160
    canvas.height = 100
    const context = canvas.getContext('2d')!
    context.fillStyle = '#2244dd'
    context.fillRect(0, 0, 160, 100)
    const png = await new Promise<Blob>((resolve, reject) => {
      canvas.toBlob((blob) => blob ? resolve(blob) : reject(new Error('PNG 생성 실패')), 'image/png')
    })
    await navigator.clipboard.write([new ClipboardItem({ 'image/png': png })])
  })
  await expect(picker).toBeEnabled()
  const uploaded = page.waitForResponse((response) => new URL(response.url()).pathname.endsWith('/media')
    && response.request().method() === 'POST')
  await page.keyboard.press('ControlOrMeta+V')
  const pasted = await uploaded
  expect(new URL(pasted.url()).searchParams.get('moderationConsent')).toBe('true')
  expect(pasted.status()).toBe(201)
  const image = await pasted.json() as { label: string; format: string }
  expect(image.format).toBe('png')
  await expect(page.getByText(image.label, { exact: true })).toBeVisible()
  await page.getByLabel('화면 비율').selectOption('PORTRAIT')
  await expect(page.getByLabel('영상 길이 (초)')).toHaveCount(0)
  await expect(page.getByRole('status').filter({ hasText: '예상 길이 6초' })).toBeVisible()
  await page.getByRole('button', { name: '영상 생성' }).click()
  await expect(page.getByText('생성 완료', { exact: true })).toBeVisible({ timeout: 30_000 })

  const playing = page.waitForResponse((response) => new URL(response.url()).pathname.endsWith('/preview'))
  await page.getByRole('button', { name: '미리보기', exact: true }).click()
  const preview = await playing
  expect([200, 206]).toContain(preview.status())
  expect(preview.headers()['content-type']).toBe('video/mp4')
  await expect(page.locator('video[controls]')).toBeVisible()
  const receiving = page.waitForEvent('download')
  await page.getByRole('button', { name: 'MP4 다운로드' }).click()
  const download = await receiving
  expect(download.suggestedFilename()).toMatch(/^moment-.*\.mp4$/)
  expect(await download.failure()).toBeNull()
})

async function loginAdministrator(page: Page) {
  const adminLogin = process.env.MOMENT_BROWSER_ADMIN_LOGIN
  const initial = process.env.MOMENT_BROWSER_ADMIN_PASSWORD
  const changed = process.env.MOMENT_BROWSER_ADMIN_NEW_PASSWORD
  if (!adminLogin || !initial) throw new Error('테스트 관리자 계정 환경변수가 필요합니다.')
  const outcome = page.getByRole('heading', { name: /반갑습니다\.|비밀번호 변경/ })
  const invalidCredentials = page.getByRole('alert').filter({ hasText: /아이디 또는 비밀번호/ })
  await login(page, adminLogin, changed || initial)
  await expect(outcome.or(invalidCredentials)).toBeVisible()
  if (changed && await invalidCredentials.isVisible()) {
    await login(page, adminLogin, initial)
  }
  await expect(outcome).toBeVisible()
  if (new URL(page.url()).pathname === '/change-password') {
    if (!changed) throw new Error('초기 관리자 비밀번호 변경에 사용할 테스트 값이 필요합니다.')
    await page.getByLabel('현재 비밀번호', { exact: true }).fill(initial)
    await page.getByLabel('새 비밀번호', { exact: true }).fill(changed)
    await page.getByLabel('새 비밀번호 확인', { exact: true }).fill(changed)
    await page.getByRole('button', { name: '비밀번호 변경', exact: true }).click()
    await expect(page).toHaveURL(/\/login$/)
    await login(page, adminLogin, changed)
  }
}

test('HEIC·MOV를 장면으로 편집하고 저장한 설정으로 MP4 생성', async ({ page }, testInfo) => {
  await loginAdministrator(page)
  const title = '타임라인 ' + randomBytes(5).toString('hex')
  await page.getByRole('link', { name: '프로젝트', exact: true }).click()
  await page.getByLabel('새 프로젝트 이름').fill(title)
  await page.getByRole('button', { name: '프로젝트 만들기' }).click()
  await expect(page.getByRole('heading', { name: title, exact: true })).toBeVisible()
  const clip = testInfo.outputPath('source.mov')
  await mkdir(dirname(clip), { recursive: true })
  await promisify(execFile)('ffmpeg', ['-nostdin', '-loglevel', 'error', '-y',
    '-f', 'lavfi', '-i', 'color=c=red:size=160x120:rate=30', '-t', '2',
    '-c:v', 'libx264', '-threads', '2', clip])
  const still = fileURLToPath(new URL('../../backend/src/test/resources/fixtures/still.heic', import.meta.url))
  const picker = page.getByLabel('원본 선택')
  await expect(picker).toBeEnabled()
  await picker.setInputFiles([still, clip])
  await expect(page.getByText('source.mov', { exact: true })).toBeVisible()
  await page.getByRole('link', { name: '장면 편집', exact: true }).click()
  await page.getByRole('button', { name: '편집 제안 만들기' }).click()
  await page.getByText('제안 장면 및 제외 원본 0개').click()
  await expect(page.getByText(/source\.mov · 2초 · 원본 0–2초/)).toBeVisible()
  await page.getByLabel('스타일 템플릿').selectOption('TRAVEL')
  await page.getByRole('button', { name: '원본 모두 추가' }).click()
  await page.getByRole('button', { name: '장면 2 위로' }).click()
  await expect(page.getByLabel('장면 원본').first().locator('option:checked')).toHaveText('source.mov')
  await page.getByLabel('장면 길이 (초)').first().fill('1')
  await page.getByLabel('시작 위치 (초)').fill('0.5')
  await page.getByLabel('자막').first().fill('여행 하이라이트')
  await page.getByLabel('화면 비율').selectOption('PORTRAIT')
  await page.getByRole('button', { name: '편집 저장' }).click()
  await expect(page.getByText('편집 내용을 저장했습니다.')).toBeVisible()
  await page.reload()
  await expect(page.getByLabel('자막').first()).toHaveValue('여행 하이라이트')
  await expect(page.getByLabel('시작 위치 (초)')).toHaveValue('0.5')
  await expect(page.getByLabel('배경음악', { exact: true })).toHaveValue('AMBIENT')
  await page.getByRole('button', { name: '편집한 영상 생성' }).click()
  await expect(page.getByText('생성 완료', { exact: true })).toBeVisible({ timeout: 30_000 })
  await expect(page.getByText(/세로 9:16 · 2\.5초/)).toBeVisible()
  await expect(page.getByRole('link', { name: '다시 편집' })).toBeVisible()
})

test('Shorts Studio에서 두 세로 클립을 만들고 ZIP으로 다운로드', async ({ page }, testInfo) => {
  test.setTimeout(90_000)
  await loginAdministrator(page)
  await page.getByRole('link', { name: '관리자', exact: true }).click()
  await page.getByRole('link', { name: 'Shorts Studio', exact: true }).click()
  const tabs = page.getByRole('navigation', { name: 'Shorts Studio 작업' })
  await expect(tabs.getByRole('link')).toHaveText(['파일 업로드', '영상 링크', '프롬프트 생성'])
  await expect(tabs.getByRole('link', { name: '파일 업로드' })).toHaveAttribute('aria-current', 'page')

  const title = '숏폼 테스트 ' + randomBytes(5).toString('hex')
  await page.getByLabel('숏폼 프로젝트 이름').fill(title)
  await page.getByRole('checkbox', { name: /사용하고 편집할 권리/ }).check()
  await page.getByRole('button', { name: '숏폼 프로젝트 만들기' }).click()
  await expect(page.getByRole('heading', { name: title, exact: true })).toBeVisible()
  await expect(tabs.getByRole('link', { name: '파일 업로드' })).toHaveAttribute('aria-current', 'page')

  await expect(page.getByLabel('영상 링크', { exact: true })).toHaveCount(0)
  await expect(page.getByLabel('영상 프롬프트', { exact: true })).toHaveCount(0)

  const source = testInfo.outputPath('shorts-source.mp4')
  await mkdir(dirname(source), { recursive: true })
  await promisify(execFile)('ffmpeg', ['-nostdin', '-loglevel', 'error', '-y',
    '-f', 'lavfi', '-i', 'color=c=red:size=160x120:rate=15', '-t', '62',
    '-c:v', 'libx264', '-threads', '2', source])
  await page.getByLabel('원본 동영상 선택').setInputFiles(source)
  await page.getByRole('button', { name: '원본 업로드' }).click()
  await expect(page.getByText('shorts-source.mp4', { exact: true })).toBeVisible()
  await expect(page.getByRole('group', { name: '클립 2', exact: true })).toBeVisible()
  await page.getByLabel('제안 클립 개수').fill('2')
  await page.getByLabel('제안 클립 길이 (초)').fill('8')
  await page.getByRole('button', { name: '균등 구간 제안' }).click()
  await expect(page.getByLabel('길이 (초)', { exact: true })).toHaveCount(2)
  await expect(page.getByLabel('길이 (초)', { exact: true }).first()).toHaveValue('8')
  await page.getByLabel('길이 (초)', { exact: true }).first().fill('11')
  await page.getByLabel('시작 (초)', { exact: true }).first().fill('0.5')
  await page.getByLabel('자막 (선택)').first().fill('숏폼 테스트 자막')
  await page.getByRole('button', { name: '클립 생성' }).click()
  await expect(page.getByText('생성 완료', { exact: true })).toHaveCount(2, { timeout: 60_000 })

  const previewing = page.waitForResponse((response) => new URL(response.url()).pathname.endsWith('/preview'))
  await page.getByRole('button', { name: '미리보기', exact: true }).first().click()
  expect([200, 206]).toContain((await previewing).status())
  await expect(page.locator('video[controls]')).toBeVisible()

  await page.getByRole('button', { name: '최근 2개 선택' }).click()
  const receiving = page.waitForEvent('download')
  await page.getByRole('button', { name: '선택한 클립 ZIP 다운로드 (2)' }).click()
  const download = await receiving
  expect(download.suggestedFilename()).toMatch(/^shorts-.+\.zip$/)
  expect(await download.failure()).toBeNull()

  await page.getByRole('button', { name: '개별 수정' }).last().click()
  await expect(page.getByLabel('자막 (선택)')).toHaveValue('숏폼 테스트 자막')
  await expect(page.getByLabel('시작 (초)', { exact: true })).toHaveValue('0.5')
})

test('관리자가 영상 작업을 조회하고 서비스 공지와 감사 기록을 확인', async ({ page }) => {
  await loginAdministrator(page)
  const admin = page.getByRole('navigation', { name: '스튜디오' }).getByRole('link', { name: '관리자', exact: true })
  await admin.click()
  await expect(page.getByRole('heading', { name: '영상 저장 공간' })).toBeVisible()
  await page.getByRole('link', { name: '영상 작업 관리', exact: true }).click()
  await page.getByLabel('작업 종류').selectOption('SHORTS')
  const filtered = page.waitForResponse((response) => {
    const url = new URL(response.url())
    return url.pathname.endsWith('/admin/video-jobs') && url.searchParams.get('kind') === 'SHORTS'
  })
  await page.getByRole('button', { name: '조회', exact: true }).click()
  expect((await filtered).ok()).toBe(true)

  await admin.click()
  await page.getByRole('link', { name: '서비스 설정', exact: true }).click()
  const notice = page.getByRole('textbox', { name: '서비스 공지', exact: true })
  await notice.fill('브라우저 운영 설정 테스트')
  await page.getByRole('button', { name: '서비스 설정 저장' }).click()
  await expect(page.getByRole('complementary', { name: '서비스 공지' })).toContainText('브라우저 운영 설정 테스트')
  await admin.click()
  await page.getByRole('link', { name: '감사 기록', exact: true }).click()
  await expect(page.getByRole('cell', { name: '서비스 설정 변경', exact: true }).first()).toBeVisible()
  await admin.click()
  await page.getByRole('link', { name: '서비스 설정', exact: true }).click()
  await page.getByRole('textbox', { name: '서비스 공지', exact: true }).fill('')
  await page.getByRole('button', { name: '서비스 설정 저장' }).click()
  await expect(page.getByText('서비스 설정을 저장했습니다.')).toBeVisible()
})

test('템플릿 제안을 미리 확인한 뒤 타임라인에 적용하고 저장', async ({ page }) => {
  await loginAdministrator(page)
  const title = '템플릿 ' + randomBytes(5).toString('hex')
  await page.getByRole('link', { name: '프로젝트', exact: true }).click()
  await page.getByLabel('새 프로젝트 이름').fill(title)
  await page.getByRole('button', { name: '프로젝트 만들기' }).click()
  await expect(page.getByRole('heading', { name: title, exact: true })).toBeVisible()
  const png = await page.evaluate(() => {
    const canvas = document.createElement('canvas')
    canvas.width = 160
    canvas.height = 100
    return canvas.toDataURL('image/png').split(',')[1]
  })
  await page.getByLabel('원본 선택').setInputFiles({ name: 'template.png', mimeType: 'image/png', buffer: Buffer.from(png, 'base64') })
  await expect(page.getByText('template.png', { exact: true })).toBeVisible()
  await page.getByRole('link', { name: '장면 편집', exact: true }).click()
  await expect(page.getByLabel('목표 길이 (초)')).toHaveCount(0)
  await page.getByRole('button', { name: '편집 제안 만들기' }).click()
  await expect(page.getByRole('heading', { name: '차분한 여행 · 1장면 · 3초' })).toBeVisible()
  await expect(page.getByRole('button', { name: '편집 저장' })).toBeDisabled()

  await page.getByRole('button', { name: '타임라인에 적용' }).click()
  await expect(page.getByLabel('장면 길이 (초)')).toHaveValue('3')
  await expect(page.getByRole('region', { name: '편집 제안' })).toHaveCount(0)
  await page.getByRole('button', { name: '제안 적용 취소' }).click()
  await expect(page.getByRole('button', { name: '편집 저장' })).toBeDisabled()
  await page.getByLabel('OpenAI 제안 사용').check()
  const suggestionButton = page.getByRole('button', { name: '편집 제안 만들기' })
  await expect(suggestionButton).toBeDisabled()
  await page.getByRole('checkbox', { name: /편집 요청과 원본 식별자/ }).check()
  await expect(suggestionButton).toBeEnabled()
  await page.getByLabel('사진과 동영상 대표 프레임 분석').check()
  await expect(page.getByText(/20초 이상 동영상은 여러 시점을 비교/)).toBeVisible()
  await expect(suggestionButton).toBeDisabled()
  const frameConsent = page.getByRole('checkbox', { name: /축소한 사진과 동영상 대표 프레임을/ })
  await frameConsent.check()
  await expect(suggestionButton).toBeEnabled()
  await page.getByLabel('사진과 동영상 대표 프레임 분석').uncheck()
  await page.getByLabel('사진과 동영상 대표 프레임 분석').check()
  await expect(frameConsent).not.toBeChecked()
  await expect(suggestionButton).toBeDisabled()
  await frameConsent.check()
  await suggestionButton.click()
  await expect(page.getByText('AI 설정을 완료하면 AI 제안을 사용할 수 있습니다.')).toBeVisible()
  await page.getByRole('button', { name: '타임라인에 적용' }).click()
  await page.getByRole('button', { name: '편집 저장' }).click()
  await expect(page.getByText('편집 내용을 저장했습니다.')).toBeVisible()
  await page.reload()
  await expect(page.getByLabel('장면 길이 (초)')).toHaveValue('3')
  await page.getByRole('button', { name: '편집한 영상 생성' }).click()
  await expect(page.getByText('생성 완료', { exact: true })).toBeVisible({ timeout: 30_000 })
})

test('관리자가 프롬프트 영상 여러 개의 비용에 동의하고 결과를 ZIP으로 받음', async ({ page }) => {
  await loginAdministrator(page)
  await page.getByRole('link', { name: '관리자', exact: true }).click()
  let created = false
  await page.route('**/api/v1/admin/shorts/prompt-videos?*', (route) => route.fulfill({
    json: { enabled: true, hasMore: false, items: created ? ['synthetic-one', 'synthetic-two'].map((id) => ({
      id, status: 'COMPLETED', aspect: '9:16', seconds: 45, totalScenes: 6, completedScenes: 6,
      errorCode: null, expiresAt: '2099-12-07T00:00:00Z', createdAt: '2026-12-07T00:00:00Z',
    })) : [] },
  }))
  await page.route('**/api/v1/admin/shorts/prompt-videos/batch', (route) => {
    created = true
    return route.fulfill({ status: 202, json: [] })
  })
  await page.route('**/api/v1/admin/shorts/prompt-videos/archive?*', (route) =>
    route.fulfill({ contentType: 'application/zip', body: 'test archive' }))
  await page.getByRole('link', { name: 'Shorts Studio', exact: true }).click()
  await page.getByRole('link', { name: '프롬프트 생성', exact: true }).click()
  await expect(page.getByLabel('숏폼 프로젝트 이름')).toHaveCount(0)
  await page.getByLabel('영상 프롬프트', { exact: true }).fill('파도가 밀려오는 해변')
  await page.getByRole('checkbox', { name: /1장면의 생성 비용/ }).check()
  await page.getByLabel('생성 영상 길이').selectOption('30-low')
  await expect(page.getByLabel('화면 자막', { exact: true })).toBeVisible()
  await expect(page.getByRole('checkbox', { name: /1장면의 생성 비용/ })).not.toBeChecked()
  await page.getByLabel('생성 영상 길이').selectOption('45')
  const create = page.getByRole('button', { name: '프롬프트 영상 생성' })
  await expect(create).toBeDisabled()
  await page.getByRole('checkbox', { name: /6장면의 생성 비용/ }).check()
  await page.getByLabel('생성 영상 개수').selectOption('2')
  await expect(create).toBeDisabled()
  await page.getByRole('checkbox', { name: /12장면의 생성 비용/ }).check()
  const request = page.waitForRequest((request) =>
    request.url().endsWith('/api/v1/admin/shorts/prompt-videos/batch') && request.method() === 'POST')
  await create.click()
  expect((await request).postDataJSON()).toEqual({ count: 2, video: {
    prompt: '파도가 밀려오는 해변', aspect: '9:16', seconds: 45, consent: true,
  } })
  await expect(page.getByRole('button', { name: 'MP4 다운로드' })).toHaveCount(2)
  await page.getByRole('checkbox', { name: 'ZIP에 추가' }).first().check()
  await page.getByRole('checkbox', { name: 'ZIP에 추가' }).last().check()
  const download = page.waitForEvent('download')
  await page.getByRole('button', { name: '선택한 영상 ZIP 다운로드 (2)' }).click()
  expect((await download).suggestedFilename()).toBe('prompt-highlights.zip')
})

test('완성된 숏폼에서 장면 번호와 새 프롬프트로 재생성을 요청', async ({ page }) => {
  await loginAdministrator(page)
  await page.getByRole('link', { name: '관리자', exact: true }).click()
  const original = {
    id: 'original-render', status: 'COMPLETED', aspect: '9:16', seconds: 30,
    totalScenes: 4, completedScenes: 4, errorCode: null, expiresAt: '2099-12-07T00:00:00Z',
    createdAt: '2026-12-07T00:00:00Z', mode: 'FULL', canRegenerate: true,
  }
  let requested = false
  await page.route('**/api/v1/admin/shorts/prompt-videos?*', (route) => route.fulfill({
    json: { enabled: true, hasMore: false, items: requested ? [{
      ...original, id: 'revised-render', status: 'ASSEMBLING', replacementScene: 2,
      completedScenes: 1, canRegenerate: false,
    }, original] : [original] },
  }))
  await page.route('**/api/v1/admin/shorts/prompt-videos/original-render/scenes/2/regenerate', (route) => {
    requested = true
    return route.fulfill({ status: 202, json: {} })
  })
  await page.getByRole('link', { name: 'Shorts Studio', exact: true }).click()
  await page.getByRole('link', { name: '프롬프트 생성', exact: true }).click()
  await expect(page.getByLabel('숏폼 프로젝트 이름')).toHaveCount(0)
  await page.getByRole('button', { name: '장면 다시 생성' }).click()
  await page.getByLabel('다시 만들 장면').selectOption('2')
  await page.getByLabel('장면 프롬프트').fill('해 질 무렵의 바다')
  const submit = page.getByRole('button', { name: '선택 장면 재생성' })
  await expect(submit).toBeDisabled()
  await page.getByRole('checkbox', { name: /장면 한 개의 생성 비용/ }).check()
  const request = page.waitForRequest((request) => request.url().endsWith('/scenes/2/regenerate'))
  await submit.click()
  expect((await request).postDataJSON()).toEqual({ prompt: '해 질 무렵의 바다', consent: true })
  await expect(page.getByText('2번 장면 재생성 · 1/1 완료')).toBeVisible()
  await expect(page.getByRole('button', { name: 'MP4 다운로드' })).toBeVisible()
})

test('영상 링크 화면에서 출처를 표시하고 YouTube 원본이 연결되면 하이라이트를 추천', async ({ page }) => {
  await loginAdministrator(page)
  await page.getByRole('link', { name: '관리자', exact: true }).click()
  await page.getByRole('link', { name: 'Shorts Studio', exact: true }).click()
  const tabs = page.getByRole('navigation', { name: 'Shorts Studio 작업' })
  await tabs.getByRole('link', { name: '영상 링크', exact: true }).click()
  await expect(page).toHaveURL(/\/admin\/shorts\/links$/)
  await expect(page.getByRole('heading', { name: '영상 링크 하이라이트', exact: true })).toBeVisible()

  const title = '링크 하이라이트 ' + randomBytes(5).toString('hex')
  await page.getByLabel('숏폼 프로젝트 이름').fill(title)
  await page.getByRole('checkbox', { name: /사용하고 편집할 권리/ }).check()
  const created = page.waitForResponse((response) =>
    new URL(response.url()).pathname === '/api/v1/admin/shorts/projects' && response.request().method() === 'POST')
  await page.getByRole('button', { name: '숏폼 프로젝트 만들기' }).click()
  const response = await created
  expect(response.status()).toBe(201)
  expect(response.request().postDataJSON()).toEqual({ title, rightsConfirmed: true, workflow: 'LINK' })
  await expect(page).toHaveURL(/\/admin\/shorts\/links\/[\w-]+$/)
  await expect(page.getByRole('heading', { name: title, exact: true })).toBeVisible()
  await expect(tabs.getByRole('link', { name: '영상 링크' })).toHaveAttribute('aria-current', 'page')
  await tabs.getByRole('link', { name: '프롬프트 생성' }).click()
  await expect(tabs.getByRole('link', { name: '프롬프트 생성' })).toHaveAttribute('aria-current', 'page')
  await page.goBack()
  await expect(page.getByRole('heading', { name: title, exact: true })).toBeVisible()
  await expect(tabs.getByRole('link', { name: '영상 링크' })).toHaveAttribute('aria-current', 'page')
  await expect(page.getByLabel('원본 동영상 선택')).toHaveCount(0)
  await expect(page.getByLabel('영상 프롬프트', { exact: true })).toHaveCount(0)

  await page.getByLabel('영상 링크', { exact: true }).fill('https://tv.naver.com/v/123456')
  await page.getByRole('checkbox', { name: '이 영상을 사용하고 편집할 권리가 있습니다.' }).check()
  await page.getByRole('button', { name: '링크로 가져오기' }).click()
  await expect(page.getByRole('link', { name: '네이버 TV 출처 영상' })).toHaveAttribute('href', 'https://tv.naver.com/v/123456')
  await expect(page.getByText(/직접 영상 주소 대기 중/)).toBeVisible()
  await expect(page.getByRole('button', { name: '클립 생성', exact: true })).toHaveCount(0)

  const projectId = new URL(page.url()).pathname.split('/').at(-1)!
  const endpoint = '**/api/v1/admin/shorts/projects/' + projectId
  const fixture = { id: 'test-link-source', label: '링크 원본', bytes: 2048, durationMs: 62000, expiresAt: '2099-12-07T00:00:00Z' }
  const youtubeUrl = 'https://www.youtube.com/watch?v=abcd1234XYZ'
  const reference = { platform: 'YOUTUBE', url: youtubeUrl }
  let imported = false
  await page.route(endpoint, async (route) => {
    const response = await route.fetch()
    await route.fulfill({ response, json: { ...(await response.json()), ...(imported ? { source: fixture, reference } : {}) } })
  })
  await page.route(endpoint + '/link', (route) => {
    imported = true
    return route.fulfill({ json: { source: fixture, reference } })
  })
  await page.route(endpoint + '/highlights', (route) => route.fulfill({
    json: { mode: 'VISUAL', cuts: [{ start: 40, length: 120, caption: '' }, { start: 270, length: 160, caption: '' }] },
  }))
  await page.getByLabel('영상 링크', { exact: true }).fill(youtubeUrl)
  const suggestions = page.waitForRequest((request) => request.url().endsWith('/highlights') && request.method() === 'POST')
  await page.getByRole('button', { name: '링크로 가져오기' }).click()
  expect((await suggestions).postDataJSON()).toEqual({ seconds: null, count: null })
  await expect(page.getByText('화면이 다른 구간 2개를 추천했습니다.')).toBeVisible()
  await expect(page.getByRole('link', { name: '출처 영상 열기' })).toHaveAttribute('href', youtubeUrl)
  await expect(page.getByRole('button', { name: '클립 생성', exact: true })).toBeEnabled()
})

test('타임라인이 비어 있어도 출력과 스타일을 저장하고 새로고침 뒤 복원', async ({ page }) => {
  await loginAdministrator(page)
  await page.getByRole('link', { name: '프로젝트', exact: true }).click()
  const title = '출력 설정 저장 ' + randomBytes(5).toString('hex')
  await page.getByLabel('새 프로젝트 이름').fill(title)
  await page.getByRole('button', { name: '프로젝트 만들기' }).click()
  await expect(page.getByRole('heading', { name: title, exact: true })).toBeVisible()
  await page.getByRole('link', { name: '장면 편집', exact: true }).click()
  await expect(page.getByLabel('해상도', { exact: true })).toHaveValue('FHD')
  await page.getByLabel('화면 비율', { exact: true }).selectOption('PORTRAIT')
  await page.getByLabel('스타일 템플릿').selectOption('HIGHLIGHTS')
  await page.getByRole('button', { name: '편집 저장' }).click()
  await expect(page.getByText('편집 내용을 저장했습니다.')).toBeVisible()
  await page.reload()
  await expect(page.getByLabel('해상도', { exact: true })).toHaveValue('FHD')
  await expect(page.getByLabel('화면 비율', { exact: true })).toHaveValue('PORTRAIT')
  await expect(page.getByLabel('스타일 템플릿')).toHaveValue('HIGHLIGHTS')
  await expect(page.getByLabel('배경음악', { exact: true })).toHaveValue('PULSE')
  await expect(page.getByRole('button', { name: '편집한 영상 생성' })).toBeDisabled()
})
