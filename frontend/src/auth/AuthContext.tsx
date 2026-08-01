import { useQuery, useQueryClient } from '@tanstack/react-query'
import { useEffect, type PropsWithChildren } from 'react'
import { Navigate, Outlet, useLocation } from 'react-router-dom'
import { api } from '../lib/api'
import { AuthContext, useAuth } from './authState'

export function AuthProvider({ children }: PropsWithChildren) {
  const queryClient = useQueryClient()
  const query = useQuery({
    queryKey: ['auth-session'],
    queryFn: api.authSession,
    staleTime: 60_000,
    retry: false,
  })
  const refresh = async () => {
    await queryClient.invalidateQueries({ queryKey: ['auth-session'] })
  }
  const logout = async () => {
    await api.logout()
    queryClient.clear()
    await queryClient.fetchQuery({ queryKey: ['auth-session'], queryFn: api.authSession })
  }
  useEffect(() => {
    const refreshExpiredSession = () => {
      void queryClient.invalidateQueries({ queryKey: ['auth-session'] })
    }
    window.addEventListener('service-map-auth-expired', refreshExpiredSession)
    return () => window.removeEventListener('service-map-auth-expired', refreshExpiredSession)
  }, [queryClient])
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
