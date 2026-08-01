import type { Page } from '@playwright/test'
import { strToU8, zipSync } from 'fflate'

export const longServiceName = 'payments-and-settlements-orchestration-service-with-a-very-long-name'

export async function uploadCatalog(page: Page) {
  const zip = zipSync({
    'application-service/config.yaml': strToU8(`
spring:
  application:
    name: application-service
  cloud:
    stream:
      binders:
        kafka:
          type: kafka
        rabbit:
          type: rabbit
      bindings:
        application-events-out-0:
          destination: application.events
          binder: kafka
        emails-out-0:
          destination: email.commands
          binder: rabbit
        generic-events-out-0:
          destination: generic.events
integration:
  document-service:
    base-url: \${DOCUMENT_URL}
    create-document: \${integration.document-service.base-url}/documents
  ${longServiceName}:
    base-url: \${PAYMENT_URL}
  customer-service:
    base-url: \${CUSTOMER_URL}
`),
    'document-service/config.yaml': strToU8(`
spring:
  application:
    name: document-service
  cloud:
    stream:
      defaultBinder: kafka
      bindings:
        application-events-in-0:
          destination: application.events
          group: documents
integration:
  application-service:
    base-url: \${APPLICATION_URL}
  archive-service:
    base-url: \${ARCHIVE_URL}
`),
    'archive-service/config.yaml': strToU8('spring:\n  application:\n    name: archive-service\n'),
    [`${longServiceName}/config.yaml`]: strToU8(`spring:
  application:
    name: ${longServiceName}
`),
    'customer-service/config.yaml': strToU8('spring:\n  application:\n    name: customer-service\n'),
    'email-service/config.yaml': strToU8(`
spring:
  application:
    name: email-service
  cloud:
    stream:
      defaultBinder: rabbit
      bindings:
        emails-in-0:
          destination: email.commands
          group: email-service
`),
  })

  await page.goto('/catalogs/new')
  await page.locator('input[type=file]').setInputFiles({
    name: 'service-map-e2e.zip',
    mimeType: 'application/zip',
    buffer: Buffer.from(zip),
  })
  await page.getByLabel('Название каталога необязательно').fill('E2E architecture')
  await page.getByRole('button', { name: 'Построить карту' }).click()
  await page.waitForURL(/\/catalogs\/catalog-.*\/map/)
  await page.locator('.service-node').first().waitFor()
  await page.locator('.map-state').waitFor({ state: 'detached' }).catch(() => undefined)
}
