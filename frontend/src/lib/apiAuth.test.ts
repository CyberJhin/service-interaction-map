import { describe, expect, it, vi } from 'vitest'
import { api } from './api'

describe('authentication API transport', () => {
  it('sends the CSRF cookie and browser session with a login request', async () => {
    document.cookie = 'XSRF-TOKEN=csrf%3Dtoken; path=/'
    const fetchMock = vi.spyOn(globalThis, 'fetch').mockResolvedValue({
      ok: true,
      status: 200,
      json: async () => ({ authenticated: true, setupRequired: false, user: null }),
    } as Response)

    await api.login({ username: 'admin', password: 'strong password' })

    expect(fetchMock).toHaveBeenCalledWith('/api/v1/auth/login', expect.objectContaining({
      method: 'POST',
      credentials: 'same-origin',
      headers: expect.objectContaining({ 'X-XSRF-TOKEN': 'csrf=token' }),
    }))
  })

  it('notifies the application when an authenticated request loses its session', async () => {
    vi.spyOn(globalThis, 'fetch').mockResolvedValue({
      ok: false,
      status: 401,
      json: async () => ({ detail: 'Authentication is required', code: 'AUTHENTICATION_REQUIRED' }),
    } as Response)
    const expired = vi.fn()
    window.addEventListener('service-map-auth-expired', expired)

    await expect(api.logout()).rejects.toMatchObject({
      status: 401,
      code: 'AUTHENTICATION_REQUIRED',
    })
    expect(expired).toHaveBeenCalledOnce()
  })
})
