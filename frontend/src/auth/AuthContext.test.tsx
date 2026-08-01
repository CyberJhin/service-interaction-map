import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import { api } from '../lib/api'
import type { AuthSession } from '../types/api'
import { AuthProvider } from './AuthContext'
import { useAuth } from './authState'

const authenticatedSession: AuthSession = {
  authenticated: true,
  setupRequired: false,
  user: {
    id: 'user-1',
    username: 'qa.admin',
    displayName: 'QA Администратор',
    role: 'ADMIN',
    enabled: true,
    createdAt: '2026-08-01T00:00:00Z',
    updatedAt: '2026-08-01T00:00:00Z',
  },
}

function SessionProbe() {
  const { session, logout } = useAuth()
  return <>
    <span>{session?.authenticated ? session.user?.displayName : 'Анонимный пользователь'}</span>
    <button onClick={() => void logout()}>Выйти</button>
  </>
}

describe('AuthProvider', () => {
  it('replaces the authenticated session locally after logout without a refetch race', async () => {
    const sessionRequest = vi.spyOn(api, 'authSession').mockResolvedValue(authenticatedSession)
    const logoutRequest = vi.spyOn(api, 'logout').mockResolvedValue(undefined)
    const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } })

    render(
      <QueryClientProvider client={queryClient}>
        <AuthProvider><SessionProbe /></AuthProvider>
      </QueryClientProvider>,
    )

    expect(await screen.findByText('QA Администратор')).toBeVisible()
    await userEvent.click(screen.getByRole('button', { name: 'Выйти' }))

    expect(await screen.findByText('Анонимный пользователь')).toBeVisible()
    expect(logoutRequest).toHaveBeenCalledOnce()
    expect(sessionRequest).toHaveBeenCalledOnce()
    expect(queryClient.getQueryData(['auth-session'])).toEqual({
      authenticated: false,
      setupRequired: false,
      user: null,
    })
  })
})
