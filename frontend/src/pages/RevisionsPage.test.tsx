import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import { describe, expect, it, vi } from 'vitest'
import { api } from '../lib/api'
import { buildIntegrationFocusUrl } from '../lib/integrationFocus'
import type { CatalogRevisionComparison } from '../types/api'
import { RevisionsPage } from './RevisionsPage'

vi.mock('../auth/authState', () => ({
  useAuth: () => ({ session: { authenticated: true, setupRequired: false, user: { id: 'local-development', username: 'local', displayName: 'Local', role: 'ADMIN', enabled: true } } }),
}))

const summary = { services: 2, yamlFiles: 2, restIntegrations: 1, messageBindings: 0, relations: 1, warnings: 0, errors: 0 }
const revisions = [
  { id: 'revision-2', catalogId: 'catalog-1', number: 2, sourceHash: 'b'.repeat(64), createdAt: '2026-01-02T00:00:00Z', summary, active: true },
  { id: 'revision-1', catalogId: 'catalog-1', number: 1, sourceHash: 'a'.repeat(64), createdAt: '2026-01-01T00:00:00Z', summary, active: false },
]
const source = { serviceId: 'client', relativeFilePath: 'client/config.yaml', yamlPath: 'integration.server.base-url', line: null, column: null, extractor: 'RestIntegrationExtractor' }
const comparison: CatalogRevisionComparison = {
  fromRevision: revisions[1], toRevision: revisions[0],
  services: { added: [], removed: [], changed: ['client'] }, relations: { added: [], removed: [], changed: ['client → server · REST'] },
  integrationSummary: { added: 0, removed: 0, modified: 1, unchanged: 0, ambiguous: 0 },
  integrationChanges: [{
    stableIdentity: 'client|REST|server|client/config.yaml|integration.server.base-url', status: 'MODIFIED', protocol: 'REST',
    before: { stableIdentity: 'same', relationId: 'relation-1', sourceServiceId: 'client', targetServiceId: 'server', externalTarget: false, protocol: 'REST', confidence: 'HIGH', integrationKey: 'server', baseUrlRaw: 'http://server', endpointTemplates: [], resolutionStrategy: 'EXACT_ID', destination: null, producerBinding: null, consumerBinding: null, producerGroup: null, consumerGroup: null, producerBinder: null, consumerBinder: null, evidence: [source], diagnostics: [], identityAmbiguous: false },
    after: { stableIdentity: 'same', relationId: 'relation-1', sourceServiceId: 'client', targetServiceId: 'server', externalTarget: false, protocol: 'REST', confidence: 'HIGH', integrationKey: 'server', baseUrlRaw: 'http://server.internal', endpointTemplates: [], resolutionStrategy: 'EXACT_ID', destination: null, producerBinding: null, consumerBinding: null, producerGroup: null, consumerGroup: null, producerBinder: null, consumerBinder: null, evidence: [source], diagnostics: [], identityAmbiguous: false },
    fieldChanges: [{ field: 'baseUrlRaw', valueType: 'STRING', beforeValue: 'http://server', afterValue: 'http://server.internal' }],
  }],
  fromParserCoverage: { configFiles: 2, recognizedServices: 2, recognizedRestIntegrations: 1, recognizedMessageBindings: 0, ignoredConfigFiles: 0, malformedYamlFiles: 0, unresolvedItems: 0, ambiguousItems: 0, diagnosticsByCode: {}, files: [{ relativePath: 'client/config.yaml', status: 'PROCESSED', reason: 'Конфигурация обработана', selectedForService: true, serviceId: 'client', diagnostics: [], restIntegrations: 1, messageBindings: 0, confidence: null }] },
  toParserCoverage: { configFiles: 2, recognizedServices: 2, recognizedRestIntegrations: 1, recognizedMessageBindings: 0, ignoredConfigFiles: 0, malformedYamlFiles: 0, unresolvedItems: 0, ambiguousItems: 0, diagnosticsByCode: {}, files: [{ relativePath: 'client/config.yaml', status: 'PROCESSED', reason: 'Конфигурация обработана', selectedForService: true, serviceId: 'client', diagnostics: [], restIntegrations: 1, messageBindings: 0, confidence: null }] },
  technicalObligations: [{ id: 'o1', severity: 'WARNING', title: 'Проверить REST-вызовы и контракт', rationale: 'Изменился адрес', integrationIdentity: 'same', status: 'OPEN' }],
  openApiDiff: { available: false, message: 'Нужны снимки', fromCollectionId: null, toCollectionId: null, services: [], summary: { servicesCompared: 0, elementsAdded: 0, elementsRemoved: 0, elementsModified: 0, breakingChanges: 0, compatibleChanges: 0, unknownChanges: 0 } },
}

describe('RevisionsPage change review', () => {
  it('shows exact field diff provenance filters and persists explicit coverage', async () => {
    vi.spyOn(api, 'status').mockResolvedValue({ catalogId: 'catalog-1', name: 'Catalog', status: 'READY', progress: 100, summary, failureCode: null, failureDetail: null, createdAt: '2026-01-01T00:00:00Z', updatedAt: '2026-01-02T00:00:00Z', currentRevisionId: 'revision-2', currentRevisionNumber: 2, role: 'OWNER' })
    vi.spyOn(api, 'revisions').mockResolvedValue(revisions)
    vi.spyOn(api, 'compareRevisions').mockResolvedValue(comparison)
    vi.spyOn(api, 'revisionCoverage').mockResolvedValue([])
    vi.spyOn(api, 'services').mockResolvedValue([{ id: 'client', displayName: 'client', resolved: true, declaredName: 'client', directoryName: 'client', sourceFile: 'client/config.yaml', diagnosticCounts: { warning: 0, error: 0 } }])
    const update = vi.spyOn(api, 'updateRevisionCoverage').mockResolvedValue({ id: 'c1', catalogId: 'catalog-1', fromRevisionId: 'revision-1', toRevisionId: 'revision-2', integrationIdentity: comparison.integrationChanges[0].stableIdentity, status: 'MANUAL', reference: 'QA-42', note: 'checked', assessedById: null, assessedByName: 'Local', assessedAt: '2026-01-02T00:00:00Z', version: 1 })
    const client = new QueryClient({ defaultOptions: { queries: { retry: false } } })
    const user = userEvent.setup()
    render(<QueryClientProvider client={client}><MemoryRouter initialEntries={['/catalogs/catalog-1/revisions']}><Routes><Route path="/catalogs/:catalogId/revisions" element={<RevisionsPage />} /></Routes></MemoryRouter></QueryClientProvider>)

    expect(await screen.findByText('Integration Change Review')).toBeVisible()
    expect(await screen.findByText('http://server.internal')).toBeVisible()
    expect(screen.getByText('Изменено: адрес сервиса')).toBeVisible()
    expect(screen.getByText('Что проверить')).toBeVisible()
    await user.click(screen.getByText('Технические детали и источник'))
    expect(screen.getAllByText(/RestIntegrationExtractor/)[0]).toBeVisible()
    expect(screen.getByText('Нужны снимки')).toBeVisible()
    await user.selectOptions(screen.getByDisplayValue('Ещё не проверено'), 'MANUAL')
    await user.type(screen.getByPlaceholderText('Ссылка на задачу, тест или CI'), 'QA-42')
    await user.type(screen.getByPlaceholderText('Что проверено и какой результат'), 'checked')
    await user.click(screen.getByRole('button', { name: 'Сохранить результат' }))
    await waitFor(() => expect(update).toHaveBeenCalledWith('catalog-1', 'revision-1', 'revision-2', expect.objectContaining({ status: 'MANUAL', reference: 'QA-42', note: 'checked' })))
  })

  it('turns endpoint snapshot JSON into readable added removed and modified changes', async () => {
    const endpointSource = { ...source, yamlPath: 'integration.inventory-service.reserve-url' }
    const beforeEndpoints = [
      { propertyName: 'cancel-url', rawValue: '${integration.inventory-service.base-url}/api/v1/reservations/{orderId}', resolvedValue: 'http://inventory-service/api/v1/reservations/{orderId}', source: { ...source, yamlPath: 'integration.inventory-service.cancel-url' } },
      { propertyName: 'reserve-url', rawValue: '${integration.inventory-service.base-url}/api/v1/reservations/{orderId}', resolvedValue: 'http://inventory-service/api/v1/reservations/{orderId}', source: endpointSource },
    ]
    const afterEndpoints = [
      { propertyName: 'reserve-url', rawValue: '${integration.inventory-service.base-url}/api/v2/reservations/{orderId}', resolvedValue: 'http://inventory-service.internal/api/v2/reservations/{orderId}', source: endpointSource },
    ]
    const richComparison: CatalogRevisionComparison = {
      ...comparison,
      integrationChanges: [{
        ...comparison.integrationChanges[0],
        before: { ...comparison.integrationChanges[0].before!, targetServiceId: 'inventory-service', endpointTemplates: beforeEndpoints },
        after: { ...comparison.integrationChanges[0].after!, targetServiceId: 'inventory-service', endpointTemplates: afterEndpoints },
        fieldChanges: [
          ...comparison.integrationChanges[0].fieldChanges,
          { field: 'endpointTemplates', valueType: 'STRING_LIST', beforeValue: beforeEndpoints, afterValue: afterEndpoints },
          { field: 'evidence', valueType: 'EVIDENCE', beforeValue: [source], afterValue: [endpointSource] },
        ],
      }],
    }
    vi.spyOn(api, 'status').mockResolvedValue({ catalogId: 'catalog-1', name: 'Catalog', status: 'READY', progress: 100, summary, failureCode: null, failureDetail: null, createdAt: '2026-01-01T00:00:00Z', updatedAt: '2026-01-02T00:00:00Z', currentRevisionId: 'revision-2', currentRevisionNumber: 2, role: 'OWNER' })
    vi.spyOn(api, 'revisions').mockResolvedValue(revisions)
    vi.spyOn(api, 'compareRevisions').mockResolvedValue(richComparison)
    vi.spyOn(api, 'revisionCoverage').mockResolvedValue([])
    vi.spyOn(api, 'services').mockResolvedValue([])
    const client = new QueryClient({ defaultOptions: { queries: { retry: false } } })
    render(<QueryClientProvider client={client}><MemoryRouter initialEntries={['/catalogs/catalog-1/revisions']}><Routes><Route path="/catalogs/:catalogId/revisions" element={<RevisionsPage />} /></Routes></MemoryRouter></QueryClientProvider>)

    expect(await screen.findByText('3 изменения')).toBeVisible()
    expect(screen.getByText('Изменён endpoint reserve-url')).toBeVisible()
    expect(screen.getByText('Удалён endpoint cancel-url')).toBeVisible()
    expect(screen.getByText('http://inventory-service.internal/api/v2/reservations/{orderId}')).toBeVisible()
    expect(screen.getByText(/совместимость request\/response DTO/)).toBeVisible()
    expect(screen.queryByText(/propertyName/)).not.toBeInTheDocument()
  })

  it('focuses removed integrations in the source revision', () => {
    const removed = { ...comparison.integrationChanges[0], status: 'REMOVED' as const, after: null }
    expect(buildIntegrationFocusUrl('catalog-1', comparison.fromRevision.id, removed)).toContain('revisionId=revision-1')
    expect(buildIntegrationFocusUrl('catalog-1', comparison.fromRevision.id, removed)).toContain('focusRelation=relation-1')
  })

  it('uploads an OpenAPI snapshot to any revision without changing the comparison direction', async () => {
    vi.spyOn(api, 'status').mockResolvedValue({ catalogId: 'catalog-1', name: 'Catalog', status: 'READY', progress: 100, summary, failureCode: null, failureDetail: null, createdAt: '2026-01-01T00:00:00Z', updatedAt: '2026-01-02T00:00:00Z', currentRevisionId: 'revision-2', currentRevisionNumber: 2, role: 'OWNER' })
    vi.spyOn(api, 'revisions').mockResolvedValue(revisions)
    vi.spyOn(api, 'compareRevisions').mockResolvedValue(comparison)
    vi.spyOn(api, 'revisionCoverage').mockResolvedValue([])
    const services = vi.spyOn(api, 'services').mockResolvedValue([{ id: 'checkout-service', displayName: 'checkout-service', resolved: true, declaredName: 'checkout-service', directoryName: 'checkout-service', sourceFile: 'checkout-service/config.yaml', diagnosticCounts: { warning: 0, error: 0 } }])
    const upload = vi.spyOn(api, 'uploadRevisionOpenApiSnapshot').mockResolvedValue({} as Awaited<ReturnType<typeof api.uploadRevisionOpenApiSnapshot>>)
    const client = new QueryClient({ defaultOptions: { queries: { retry: false } } })
    const user = userEvent.setup()
    render(<QueryClientProvider client={client}><MemoryRouter initialEntries={['/catalogs/catalog-1/revisions']}><Routes><Route path="/catalogs/:catalogId/revisions" element={<RevisionsPage />} /></Routes></MemoryRouter></QueryClientProvider>)

    const version = await screen.findByLabelText('Версия каталога')
    expect(version).toHaveValue('revision-2')
    await user.selectOptions(version, 'revision-1')
    await waitFor(() => expect(services).toHaveBeenCalledWith('catalog-1', undefined, 'revision-1'))
    expect(screen.getByLabelText('Было')).toHaveValue('revision-1')
    expect(screen.getByLabelText('Стало')).toHaveValue('revision-2')

    const document = new File(['openapi: 3.0.3'], 'checkout-service-openapi-v1.yaml', { type: 'application/yaml' })
    await user.upload(screen.getByLabelText('Файл OpenAPI'), document)
    await user.click(await screen.findByRole('button', { name: 'Приложить к checkout-service · v1' }))

    await waitFor(() => expect(upload).toHaveBeenCalledWith('catalog-1', 'revision-1', 'checkout-service', document))
    expect(await screen.findByText('OpenAPI приложен к checkout-service · v1')).toBeVisible()
  })

  it('swaps comparison revisions when the opposite selected version is chosen', async () => {
    vi.spyOn(api, 'status').mockResolvedValue({ catalogId: 'catalog-1', name: 'Catalog', status: 'READY', progress: 100, summary, failureCode: null, failureDetail: null, createdAt: '2026-01-01T00:00:00Z', updatedAt: '2026-01-02T00:00:00Z', currentRevisionId: 'revision-2', currentRevisionNumber: 2, role: 'OWNER' })
    vi.spyOn(api, 'revisions').mockResolvedValue(revisions)
    vi.spyOn(api, 'compareRevisions').mockResolvedValue(comparison)
    vi.spyOn(api, 'revisionCoverage').mockResolvedValue([])
    vi.spyOn(api, 'services').mockResolvedValue([])
    const client = new QueryClient({ defaultOptions: { queries: { retry: false } } })
    const user = userEvent.setup()
    render(<QueryClientProvider client={client}><MemoryRouter initialEntries={['/catalogs/catalog-1/revisions']}><Routes><Route path="/catalogs/:catalogId/revisions" element={<RevisionsPage />} /></Routes></MemoryRouter></QueryClientProvider>)

    const from = await screen.findByLabelText('Было')
    const to = screen.getByLabelText('Стало')
    expect(from).toHaveValue('revision-1')
    expect(to).toHaveValue('revision-2')

    await user.selectOptions(from, 'revision-2')

    expect(from).toHaveValue('revision-2')
    expect(to).toHaveValue('revision-1')
  })

  it('shows immutable previous and current manual coverage values', async () => {
    const current = { id: 'coverage-1', catalogId: 'catalog-1', fromRevisionId: 'revision-1', toRevisionId: 'revision-2', integrationIdentity: comparison.integrationChanges[0].stableIdentity, status: 'AUTOMATED' as const, reference: 'CI-2', note: 'second', assessedById: 'user-2', assessedByName: 'Automation Owner', assessedAt: '2026-01-03T00:00:00Z', version: 2 }
    const previous = { ...current, status: 'MANUAL' as const, reference: 'QA-1', note: 'first', assessedById: 'user-1', assessedByName: 'Reviewer', assessedAt: '2026-01-02T00:00:00Z', version: 1 }
    vi.spyOn(api, 'status').mockResolvedValue({ catalogId: 'catalog-1', name: 'Catalog', status: 'READY', progress: 100, summary, failureCode: null, failureDetail: null, createdAt: '2026-01-01T00:00:00Z', updatedAt: '2026-01-02T00:00:00Z', currentRevisionId: 'revision-2', currentRevisionNumber: 2, role: 'OWNER' })
    vi.spyOn(api, 'revisions').mockResolvedValue(revisions)
    vi.spyOn(api, 'compareRevisions').mockResolvedValue(comparison)
    vi.spyOn(api, 'revisionCoverage').mockResolvedValue([current])
    vi.spyOn(api, 'revisionCoverageHistory').mockResolvedValue([{ previous, current }])
    vi.spyOn(api, 'services').mockResolvedValue([])
    const client = new QueryClient({ defaultOptions: { queries: { retry: false } } })
    const user = userEvent.setup()
    render(<QueryClientProvider client={client}><MemoryRouter initialEntries={['/catalogs/catalog-1/revisions']}><Routes><Route path="/catalogs/:catalogId/revisions" element={<RevisionsPage />} /></Routes></MemoryRouter></QueryClientProvider>)

    await user.click(await screen.findByRole('button', { name: 'История проверки' }))

    expect(await screen.findByText('MANUAL → AUTOMATED')).toBeVisible()
    expect(screen.getByText('QA-1 → CI-2')).toBeVisible()
    expect(screen.getByText('first → second')).toBeVisible()
    expect(screen.getByText(/v2 · Automation Owner/)).toBeVisible()
  })
})
