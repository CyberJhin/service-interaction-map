import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import { describe, expect, it, vi } from 'vitest'
import { SetupPage } from './SetupPage'

vi.mock('../auth/authState', () => ({
  useAuth: () => ({ refresh: vi.fn() }),
}))

describe('SetupPage', () => {
  it('keeps submit actionable and explains account constraints', () => {
    const queryClient = new QueryClient({ defaultOptions: { mutations: { retry: false } } })
    render(
      <QueryClientProvider client={queryClient}>
        <MemoryRouter><SetupPage /></MemoryRouter>
      </QueryClientProvider>,
    )

    expect(screen.getByRole('button', { name: 'Создать администратора' })).toBeEnabled()
    expect(screen.getByText(/Не менее 12 символов/)).toBeVisible()
    expect(screen.getByLabelText('Пароль')).toHaveAttribute('minlength', '12')
    expect(screen.getByLabelText('Логин')).toHaveAttribute('pattern', '[A-Za-z0-9][A-Za-z0-9._-]{2,63}')
  })
})
