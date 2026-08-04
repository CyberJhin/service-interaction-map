import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import { describe, expect, it, vi } from 'vitest'
import { api } from '../lib/api'
import type { OpenApiProfile } from '../types/api'
import { OpenApiSourcesPage } from './OpenApiSourcesPage'

vi.mock('../auth/authState', () => ({
  useAuth: () => ({
    session: { authenticated: true, setupRequired: false, user: { id: 'admin-id', username: 'admin', displayName: 'Администратор', role: 'ADMIN', enabled: true } },
  }),
}))

const profile: OpenApiProfile = {
  id: 'dev', displayName: 'DEV', active: true, prefixMatch: 'ch-', maxParallelRequests: 8,
  connectTimeoutMs: 2000, readTimeoutMs: 10000, maxDocumentBytes: 10485760, maxRetries: 1,
  allowedHosts: ['host1', '*.dev.company.local'], version: 1, updatedAt: '2026-08-04T00:00:00Z',
  sources: [
    { id: 'common-gateway', displayName: 'Общий gateway', kind: 'COMMON_GATEWAY', urlTemplate: 'http://host1/api/v1/{serviceId}/v3/api-docs', enabled: true },
    { id: 'individual-host', displayName: 'Индивидуальный host', kind: 'INDIVIDUAL_HOST', urlTemplate: 'http://{serviceId}.dev.company.local/{serviceId}/v3/api-docs', enabled: true },
  ],
  routing: [
    { group: 'PREFIX', sourceId: 'individual-host', priority: 1 },
    { group: 'PREFIX', sourceId: 'common-gateway', priority: 2 },
    { group: 'DEFAULT', sourceId: 'common-gateway', priority: 1 },
    { group: 'DEFAULT', sourceId: 'individual-host', priority: 2 },
  ],
}

describe('OpenApiSourcesPage', () => {
  it('previews draft URLs probes backend and saves routing settings', async () => {
    vi.spyOn(api, 'openApiProfile').mockResolvedValue(profile)
    vi.spyOn(api, 'previewOpenApiProfile').mockResolvedValue({
      serviceId: 'order-service', matchedRule: 'DEFAULT', prefixMatch: 'ch-',
      urls: [{ order: 1, sourceId: 'common-gateway', sourceName: 'Общий gateway', sourceKind: 'COMMON_GATEWAY', url: 'http://host1/api/v1/order-service/v3/api-docs' }],
    })
    const probe = vi.spyOn(api, 'probeOpenApiProfile').mockResolvedValue({
      serviceId: 'order-service', results: [{ sourceId: 'common-gateway', sourceName: 'Общий gateway', url: 'http://host1/api/v1/order-service/v3/api-docs', status: 'SUCCESS', httpStatus: 200, specificationVersion: '3.0.1', operationCount: 42, schemaCount: 83, durationMs: 412, error: null }],
    })
    const update = vi.spyOn(api, 'updateOpenApiProfile').mockImplementation(async (_version, draft) => ({ ...profile, ...draft, version: 2 }))
    const client = new QueryClient({ defaultOptions: { queries: { retry: false } } })
    const user = userEvent.setup()
    render(<QueryClientProvider client={client}><MemoryRouter initialEntries={['/admin/openapi-sources']}><OpenApiSourcesPage /></MemoryRouter></QueryClientProvider>)

    expect(await screen.findByDisplayValue('DEV')).toBeVisible()
    expect(await screen.findByText('http://host1/api/v1/order-service/v3/api-docs')).toBeVisible()
    await user.click(screen.getByRole('button', { name: 'Проверить' }))
    expect(probe).toHaveBeenCalled()
    expect(await screen.findByText(/42 операций · 83 DTO/)).toBeVisible()

    await user.clear(screen.getByLabelText('Префикс особого маршрута'))
    await user.type(screen.getByLabelText('Префикс особого маршрута'), 'core-')
    await user.click(screen.getByRole('button', { name: 'Сохранить правила' }))
    await waitFor(() => expect(update).toHaveBeenCalledWith(1, expect.objectContaining({ prefixMatch: 'core-' })))
  })

  it('adds multiple custom URL variants to both fallback chains', async () => {
    vi.spyOn(api, 'openApiProfile').mockResolvedValue(profile)
    vi.spyOn(api, 'previewOpenApiProfile').mockResolvedValue({ serviceId: 'order-service', matchedRule: 'DEFAULT', prefixMatch: 'ch-', urls: [] })
    const update = vi.spyOn(api, 'updateOpenApiProfile').mockImplementation(async (_version, draft) => ({ ...profile, ...draft, version: 2 }))
    const user = userEvent.setup()
    render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><MemoryRouter><OpenApiSourcesPage /></MemoryRouter></QueryClientProvider>)

    expect(await screen.findByText('URL-шаблоны · 2')).toBeVisible()
    await user.click(screen.getByRole('button', { name: 'Добавить URL-вариант' }))
    await user.click(screen.getByRole('button', { name: 'Добавить URL-вариант' }))
    expect(screen.getByText('URL-шаблоны · 4')).toBeVisible()
    expect(screen.getAllByRole('option', { name: 'Дополнительный URL' })).toHaveLength(4)

    await user.click(screen.getByRole('button', { name: 'Сохранить правила' }))
    await waitFor(() => expect(update).toHaveBeenCalled())
    const saved = update.mock.calls[0][1]
    expect(saved.sources.filter((source) => source.kind === 'CUSTOM')).toHaveLength(2)
    expect(saved.routing.filter((rule) => rule.group === 'PREFIX')).toHaveLength(4)
    expect(saved.routing.filter((rule) => rule.group === 'DEFAULT')).toHaveLength(4)
  })
})
