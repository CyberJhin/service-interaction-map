import { expect, test } from '@playwright/test'
import { uploadCatalog } from './catalog-fixture'

test('creates a shared map and lets its owner make it private again', async ({ page }) => {
  await uploadCatalog(page)
  await page.getByRole('button', { name: 'Сохранить карту' }).click()
  const saveDialog = page.getByRole('dialog', { name: 'Сохранить карту' })
  await saveDialog.getByLabel('Название').fill('Общая архитектура')
  await saveDialog.getByLabel(/Общая/).click()
  await saveDialog.getByRole('button', { name: 'Сохранить', exact: true }).click()

  const catalogId = catalogIdFromUrl(page.url())
  await page.goto(`/catalogs/${catalogId}/saved-maps`)
  const card = page.locator('.saved-map-card').filter({ hasText: 'Общая архитектура' })
  await expect(card.getByText(/Общая · владелец/)).toBeVisible()
  await card.getByRole('button', { name: 'Настроить доступ' }).click()

  const accessDialog = page.getByRole('dialog', { name: 'Доступ к «Общая архитектура»' })
  await expect(accessDialog.getByRole('button', { name: /Общая/ })).toHaveClass(/is-selected/)
  await accessDialog.getByRole('button', { name: /Личная/ }).click()
  await accessDialog.getByRole('button', { name: 'Готово' }).click()
  await expect(card.getByText(/Личная · владелец/)).toBeVisible()
})

test('protects unsaved saved-map changes from browser back navigation', async ({ page }) => {
  await uploadCatalog(page)
  await createSavedMap(page, 'QA navigation guard')

  await page.getByRole('button', { name: 'OUTGOING' }).click()
  await expect(page.getByText('Есть несохранённые изменения')).toBeVisible()

  const dialogPromise = page.waitForEvent('dialog')
  const backPromise = page.goBack()
  const dialog = await dialogPromise
  expect(dialog.type()).toBe('confirm')
  expect(dialog.message()).toContain('несохранённые изменения')
  await dialog.dismiss()
  await backPromise

  await expect(page.getByText('Есть несохранённые изменения')).toBeVisible()
  await expect(page.getByRole('button', { name: 'OUTGOING' })).toHaveAttribute('aria-pressed', 'true')
})

test('offers recovery actions on an optimistic-lock conflict', async ({ page }) => {
  await uploadCatalog(page)
  const catalogId = catalogIdFromUrl(page.url())
  const savedMapId = await createSavedMap(page, 'QA conflict')

  const currentResponse = await page.request.get(`/api/v1/catalogs/${catalogId}/saved-maps/${savedMapId}`)
  expect(currentResponse.ok()).toBe(true)
  const current = await currentResponse.json()
  const externalUpdate = await page.request.put(`/api/v1/catalogs/${catalogId}/saved-maps/${savedMapId}`, {
    data: {
      name: current.name,
      description: current.description,
      state: { ...current.state, layout: 'LAYERED' },
      version: current.version,
    },
  })
  expect(externalUpdate.ok()).toBe(true)

  await page.getByRole('button', { name: 'OUTGOING' }).click()
  await page.getByRole('button', { name: 'Сохранить', exact: true }).click()

  const conflict = page.getByRole('alert').filter({ hasText: 'Карта уже изменена в другой сессии' })
  await expect(conflict).toBeVisible()
  await expect(conflict.getByText('На сервере уже версия 2.', { exact: false })).toBeVisible()
  await expect(conflict.getByRole('button', { name: 'Загрузить актуальную' })).toBeVisible()
  await conflict.getByRole('button', { name: 'Сохранить как копию' }).click()

  const saveCopyDialog = page.getByRole('dialog', { name: 'Сохранить как новую карту' })
  await expect(saveCopyDialog).toBeVisible()
  await expect(saveCopyDialog.getByLabel('Название')).toHaveValue('QA conflict — копия')
  await expect(page.getByRole('button', { name: 'OUTGOING' })).toHaveAttribute('aria-pressed', 'true')
})

test('shows immutable versions, audit events and restores through a new version', async ({ page }) => {
  await uploadCatalog(page)
  const catalogId = catalogIdFromUrl(page.url())
  const savedMapId = await createSavedMap(page, 'QA history')
  const current = await (await page.request.get(`/api/v1/catalogs/${catalogId}/saved-maps/${savedMapId}`)).json()
  let restoreBody: { sourceVersion: number; expectedVersion: number } | undefined
  const currentMap = { ...current, version: 2 }
  const oldVersion = { ...current, version: 1, changeType: 'CREATED', changeSummary: 'Карта создана', actorName: 'QA', actorId: null, createdAt: current.createdAt }
  const currentVersion = { ...currentMap, changeType: 'UPDATED', changeSummary: 'Состояние карты сохранено', actorName: 'QA Editor', actorId: null, createdAt: current.updatedAt }
  await page.route(`**/api/v1/catalogs/${catalogId}/saved-maps`, (route) => route.fulfill({ json: [currentMap] }))
  await page.route(`**/api/v1/catalogs/${catalogId}/saved-maps/${savedMapId}/history`, (route) => route.fulfill({ json: [currentVersion, oldVersion] }))
  await page.route(`**/api/v1/catalogs/${catalogId}/saved-maps/${savedMapId}/activity`, (route) => route.fulfill({ json: [{ id: 'event-1', action: 'UPDATED', mapVersion: 2, actorId: null, actorName: 'QA Editor', details: { summary: 'Состояние карты сохранено' }, createdAt: current.updatedAt }] }))
  await page.route(`**/api/v1/catalogs/${catalogId}/saved-maps/${savedMapId}/restore`, async (route) => {
    restoreBody = route.request().postDataJSON()
    await route.fulfill({ json: { ...current, version: 3 } })
  })

  await page.goto(`/catalogs/${catalogId}/saved-maps`)
  const card = page.locator('.saved-map-card').filter({ hasText: 'QA history' })
  await card.getByRole('button', { name: 'История и аудит' }).click()
  const dialog = page.getByRole('dialog', { name: 'История «QA history»' })
  await expect(dialog.getByText('Версия 2 · изменение')).toBeVisible()
  await dialog.getByRole('button', { name: 'Аудит' }).click()
  await expect(dialog.getByText('Карта изменена')).toBeVisible()
  await dialog.getByRole('button', { name: 'Версии' }).click()
  page.once('dialog', (confirmation) => confirmation.accept())
  await dialog.locator('.history-entry').filter({ hasText: 'Версия 1' }).getByRole('button', { name: 'Восстановить' }).click()
  await expect.poll(() => restoreBody).toEqual({ sourceVersion: 1, expectedVersion: 2 })
})

test('shows a retryable error without a false empty state', async ({ page }) => {
  await uploadCatalog(page)
  const catalogId = catalogIdFromUrl(page.url())
  await page.route(`**/api/v1/catalogs/${catalogId}/saved-maps`, async (route) => {
    await route.fulfill({
      status: 503,
      contentType: 'application/problem+json',
      body: JSON.stringify({ code: 'QA_UNAVAILABLE', detail: 'QA unavailable' }),
    })
  })

  await page.goto(`/catalogs/${catalogId}/saved-maps`)
  await expect(page.getByRole('heading', { name: 'Не удалось загрузить карты' })).toBeVisible()
  await expect(page.getByRole('button', { name: 'Повторить' })).toBeVisible()
  await expect(page.getByRole('heading', { name: 'Пока нет сохранённых карт' })).toHaveCount(0)
})

async function createSavedMap(page: import('@playwright/test').Page, name: string) {
  await page.getByRole('button', { name: 'Сохранить карту' }).click()
  const dialog = page.getByRole('dialog', { name: 'Сохранить карту' })
  await dialog.getByLabel('Название').fill(name)
  await dialog.getByRole('button', { name: 'Сохранить', exact: true }).click()
  await expect(page).toHaveURL(/savedMap=map-/)
  return new URL(page.url()).searchParams.get('savedMap')!
}

function catalogIdFromUrl(value: string) {
  return new URL(value).pathname.split('/')[2]
}
