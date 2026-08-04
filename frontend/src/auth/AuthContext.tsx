import { useQuery, useQueryClient } from '@tanstack/react-query'
import { useCallback, useEffect, type PropsWithChildren } from 'react'
import { Navigate, Outlet, useLocation } from 'react-router-dom'
import { api } from '../lib/api'
import type { AuthSession } from '../types/api'
import { AuthContext, useAuth } from './authState'

const authSessionKey = ['auth-session'] as const
const anonymousSession: AuthSession = {
  authenticated: false,
  setupRequired: false,
  user: null,
}

export function AuthProvider({ children }: PropsWithChildren) {
  const queryClient = useQueryClient()
  const query = useQuery({
    queryKey: authSessionKey,
    queryFn: api.authSession,
    staleTime: 60_000,
    retry: false,
  })
  const refresh = async () => {
    await queryClient.invalidateQueries({ queryKey: authSessionKey })
  }
  const clearAuthenticatedState = useCallback(async () => {
    await queryClient.cancelQueries()
    queryClient.setQueryData<AuthSession>(authSessionKey, anonymousSession)
    queryClient.removeQueries({
      predicate: (cachedQuery) => cachedQuery.queryKey[0] !== authSessionKey[0],
    })
  }, [queryClient])
  const logout = async () => {
    await api.logout()
    await clearAuthenticatedState()
  }
  useEffect(() => {
    const refreshExpiredSession = () => {
      void clearAuthenticatedState()
    }
    window.addEventListener('service-map-auth-expired', refreshExpiredSession)
    return () => window.removeEventListener('service-map-auth-expired', refreshExpiredSession)
  }, [clearAuthenticatedState])
  return (
    <AuthContext.Provider value={{ session: query.data, refresh, logout }}>
      {query.isPending ? <div className="route-loading">Проверяем сеанс…</div> : children}
    </AuthContext.Provider>
  )
}

export function AuthGate() {
  const { session } = useAuth()
  const location = useLocation()
  if (!session) return <div className="route-loading">Не удалось проверить сеанс.</div>
  if (session.setupRequired) return <Navigate to="/setup" replace state={{ from: location }} />
  if (!session.authenticated) return <Navigate to="/login" replace state={{ from: location }} />
  return <Outlet />
}

export function PublicAuthGate({ setup }: { setup?: boolean }) {
  const { session } = useAuth()
  if (!session) return <div className="route-loading">Проверяем сеанс…</div>
  if (setup && !session.setupRequired) return <Navigate to={session.authenticated ? '/' : '/login'} replace />
  if (!setup && session.setupRequired) return <Navigate to="/setup" replace />
  if (session.authenticated) return <Navigate to="/" replace />
  return <Outlet />
}
