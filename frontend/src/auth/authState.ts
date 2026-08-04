import { createContext, useContext } from 'react'
import type { AuthSession } from '../types/api'

export interface AuthContextValue {
  session?: AuthSession
  refresh: () => Promise<void>
  logout: () => Promise<void>
}

export const AuthContext = createContext<AuthContextValue | undefined>(undefined)

export function useAuth() {
  const context = useContext(AuthContext)
  if (!context) throw new Error('AuthProvider is missing')
  return context
}
