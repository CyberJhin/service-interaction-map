import { expect, test } from '@playwright/test'
import { strToU8, zipSync } from 'fflate'
import { uploadCatalog } from './catalog-fixture'

test('uploads a new catalog revision, compares it and migrates a saved map through a copy', async ({ page }) => {
  await uploadCatalog(page)
  await page.getByRole('button', { name: 'Сохранить карту', exact: true }).click()
  await page.getByRole('textbox', { name: 'Название' }).fill('Revision E2E map')
  await page.getByRole('button', { name: 'Сохранить', exact: true }).click()
  await expect(page.getByText('Карта сохранена')).toBeVisible()

  await page.getByRole('link', { name: 'Ревизии' }).click()
  await expect(page.getByRole('heading', { name: 'Ревизии каталога' })).toBeVisible()
  await page.locator('input[type=file]').setInputFiles({
    name: 'service-map-e2e-v2.zip',
    mimeType: 'application/zip',
    buffer: Buffer.from(secondRevisionZip()),
  })
  await page.getByRole('button', { name: 'Создать ревизию' }).click()
  await expect(page.getByText('Ревизия 2')).toBeVisible()
  await expect(page.getByRole('heading', { name: 'R1 R2' })).toBeVisible()
  await expect(page.getByText('inventory-service', { exact: true })).toBeVisible()

  await page.getByRole('link', { name: 'Сохранённые карты' }).click()
  const sourceCard = page.getByRole('article').filter({ hasText: 'Revision E2E map' })
  await expect(sourceCard.getByText('R1 · есть новая')).toBeVisible()
  await sourceCard.getByRole('button', { name: 'Перенести' }).click()
  const dialog = page.getByRole('dialog', { name: 'Обновить «Revision E2E map»' })
  await expect(dialog.getByText('R1 R2')).toBeVisible()
  await dialog.getByRole('button', { name: 'Создать копию на новой ревизии' }).click()

  await expect(page.getByText('Revision E2E map — ревизия 2')).toBeVisible()
  await expect(page.getByText('R2', { exact: true })).toBeVisible()
  await expect(sourceCard.getByText('R1 · есть новая')).toBeVisible()
})

function secondRevisionZip() {
  return zipSync({
    'application-service/config.yaml': strToU8(`
spring:
  application:
    name: application-service
integration:
  inventory-service:
    base-url: http://inventory-service
  customer-service:
    base-url: http://customer-service
`),
    'inventory-service/config.yaml': strToU8('spring:\n  application:\n    name: inventory-service\n'),
    'customer-service/config.yaml': strToU8('spring:\n  application:\n    name: customer-service\n'),
  })
}
