import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import { describe, expect, it, vi } from 'vitest'
import { api } from '../lib/api'
import { CatalogsPage } from './CatalogsPage'

vi.mock('../auth/authState', () => ({
  useAuth: () => ({
    session: { user: { id: 'user-1', username: 'analyst', displayName: 'Аналитик', role: 'USER' } },
    logout: vi.fn(),
  }),
}))

describe('CatalogsPage', () => {
  it('shows every accessible catalog with its workspace role', async () => {
    vi.spyOn(api, 'catalogs').mockResolvedValue([
      { catalogId: 'catalog-a', name: 'Платежи', status: 'READY', summary: { services: 12, yamlFiles: 12, restIntegrations: 8, messageBindings: 15, relations: 23, warnings: 0, errors: 0 }, currentRevisionNumber: 3, updatedAt: '2026-08-01T10:00:00Z', role: 'EDITOR' },
      { catalogId: 'catalog-b', name: 'Доставка', status: 'READY', summary: { services: 8, yamlFiles: 8, restIntegrations: 5, messageBindings: 4, relations: 9, warnings: 1, errors: 0 }, currentRevisionNumber: 1, updatedAt: '2026-08-01T11:00:00Z', role: 'VIEWER' },
    ])
    const client = new QueryClient({ defaultOptions: { queries: { retry: false } } })
    render(<QueryClientProvider client={client}><MemoryRouter><CatalogsPage /></MemoryRouter></QueryClientProvider>)

    expect(await screen.findByText('Платежи')).toBeVisible()
    expect(screen.getByText('Доставка')).toBeVisible()
    expect(screen.getByText('Редактор')).toBeVisible()
    expect(screen.getByText('Просмотр')).toBeVisible()
    expect(screen.getAllByRole('link', { name: 'Открыть' })).toHaveLength(2)
  })
})
