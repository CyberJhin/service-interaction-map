import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import { describe, expect, it, vi } from 'vitest'
import { api } from '../lib/api'
import type { OpenApiCollection, OpenApiCollectionDetails } from '../types/api'
import { OpenApiCollectionsPage } from './OpenApiCollectionsPage'

vi.mock('../auth/authState', () => ({
  useAuth: () => ({
    session: { authenticated: true, setupRequired: false, user: { id: 'admin-id', username: 'admin', displayName: 'Администратор', role: 'ADMIN', enabled: true } },
  }),
}))

const collection: OpenApiCollection = {
  id: 'collection-1', catalogId: 'catalog-1', catalogRevisionId: 'revision-1', number: 3,
  status: 'COMPLETED_WITH_ERRORS', trigger: 'MANUAL', requestedByName: 'Администратор',
  profileName: 'DEV', profileVersion: 2,
  counts: { total: 2, processed: 2, success: 1, missing: 1, authError: 0, unavailable: 0, invalid: 0 },
  createdAt: '2026-08-04T10:00:00Z', startedAt: '2026-08-04T10:00:01Z', finishedAt: '2026-08-04T10:00:02Z', failureDetail: null,
}

const details: OpenApiCollectionDetails = {
  collection,
  services: [
    { serviceId: 'orders-service', status: 'SUCCESS', usedSourceId: 'gateway', usedSourceKind: 'COMMON_GATEWAY', documentHash: 'abc', operationCount: 4, schemaCount: 7, errorCode: null, errorDetail: null, startedAt: '2026-08-04T10:00:01Z', finishedAt: '2026-08-04T10:00:02Z', documentReceivedAt: '2026-08-04T10:00:02Z', attempts: [{ sourceId: 'gateway', sourceKind: 'COMMON_GATEWAY', url: 'http://gateway/orders/v3/api-docs', status: 'SUCCESS', httpStatus: 200, durationMs: 90, errorCode: null, errorDetail: null }] },
    { serviceId: 'billing-service', status: 'NOT_FOUND', usedSourceId: null, usedSourceKind: null, documentHash: null, operationCount: 0, schemaCount: 0, errorCode: 'NOT_FOUND', errorDetail: 'HTTP 404', startedAt: '2026-08-04T10:00:01Z', finishedAt: '2026-08-04T10:00:02Z', documentReceivedAt: null, attempts: [] },
  ],
}

describe('OpenApiCollectionsPage', () => {
  it('starts snapshots, opens immutable details and retries errors', async () => {
    vi.spyOn(api, 'catalogs').mockResolvedValue([{ catalogId: 'catalog-1', name: 'Commerce', status: 'READY', summary: null, currentRevisionNumber: 1, updatedAt: '2026-08-04T00:00:00Z', role: 'OWNER' }])
    vi.spyOn(api, 'openApiCollections').mockResolvedValue([collection])
    vi.spyOn(api, 'openApiCollection').mockResolvedValue(details)
    const start = vi.spyOn(api, 'startOpenApiCollection').mockResolvedValue({ ...collection, id: 'collection-2', number: 4, status: 'QUEUED' })
    const retry = vi.spyOn(api, 'retryOpenApiCollectionErrors').mockResolvedValue({ ...collection, id: 'collection-3', number: 5, status: 'QUEUED' })
    const client = new QueryClient({ defaultOptions: { queries: { retry: false } } })
    const user = userEvent.setup()
    render(<QueryClientProvider client={client}><MemoryRouter initialEntries={['/admin/openapi-collections']}><OpenApiCollectionsPage /></MemoryRouter></QueryClientProvider>)

    expect(await screen.findByText(/Сбор #3/)).toBeVisible()
    await user.click(screen.getByText(/Сбор #3/))
    expect(await screen.findByText('orders-service')).toBeVisible()
    expect(screen.getByText(/4 операций · 7 DTO/)).toBeVisible()
    await user.click(screen.getByRole('button', { name: /Повторить ошибки/ }))
    await waitFor(() => expect(retry).toHaveBeenCalledWith('collection-1'))

    await user.click(screen.getByRole('button', { name: /Запустить сбор/ }))
    await waitFor(() => expect(start).toHaveBeenCalledWith('catalog-1'))
  })
})
