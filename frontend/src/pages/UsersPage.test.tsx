import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import { describe, expect, it, vi } from 'vitest'
import { api } from '../lib/api'
import { UsersPage } from './UsersPage'

const refresh = vi.fn()
vi.mock('../auth/authState', () => ({
  useAuth: () => ({
    session: { authenticated: true, setupRequired: false, user: { id: 'admin-id', username: 'admin', displayName: 'Администратор', role: 'ADMIN', enabled: true } },
    refresh,
  }),
}))

describe('UsersPage', () => {
  it('edits an account and manages its catalog role', async () => {
    const analyst = { id: 'analyst-id', username: 'analyst', displayName: 'Аналитик', role: 'USER' as const, enabled: true, createdAt: '', updatedAt: '' }
    vi.spyOn(api, 'users').mockResolvedValue([
      { id: 'admin-id', username: 'admin', displayName: 'Администратор', role: 'ADMIN', enabled: true, createdAt: '', updatedAt: '' },
      analyst,
    ])
    vi.spyOn(api, 'userCatalogAccess').mockResolvedValue([{ catalogId: 'catalog-1', name: 'Платежи', role: 'VIEWER', inherited: false }])
    const update = vi.spyOn(api, 'updateUser').mockResolvedValue(analyst)
    const setCatalogRole = vi.spyOn(api, 'setCatalogMember').mockResolvedValue({ userId: analyst.id, username: analyst.username, displayName: analyst.displayName, role: 'EDITOR', createdAt: '', updatedAt: '' })
    const user = userEvent.setup()
    const client = new QueryClient({ defaultOptions: { queries: { retry: false } } })
    render(<QueryClientProvider client={client}><MemoryRouter><UsersPage /></MemoryRouter></QueryClientProvider>)

    expect(await screen.findByText('Аналитик')).toBeVisible()
    await user.click(screen.getAllByRole('button', { name: 'Изменить' })[1])
    expect(await screen.findByText('Платежи')).toBeVisible()
    await user.click(screen.getByRole('button', { name: 'Сохранить аккаунт' }))
    expect(update).toHaveBeenCalledWith('analyst-id', {
      username: 'analyst', displayName: 'Аналитик', role: 'USER', enabled: true,
    })
    await user.selectOptions(screen.getByRole('combobox', { name: 'Доступ к Платежи' }), 'EDITOR')
    expect(setCatalogRole).toHaveBeenCalledWith('catalog-1', { username: 'analyst', role: 'EDITOR' })
  })
})
