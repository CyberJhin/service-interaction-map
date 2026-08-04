import { useMutation } from '@tanstack/react-query'
import { GitBranch, LockKeyhole } from 'lucide-react'
import { useState, type FormEvent, type ReactNode } from 'react'
import { useLocation, useNavigate } from 'react-router-dom'
import { useAuth } from '../auth/authState'
import { api } from '../lib/api'

export function LoginPage() {
  const navigate = useNavigate()
  const location = useLocation()
  const { refresh } = useAuth()
  const [username, setUsername] = useState('')
  const [password, setPassword] = useState('')
  const login = useMutation({
    mutationFn: () => api.login({ username, password }),
    onSuccess: async () => {
      await refresh()
      const target = (location.state as { from?: { pathname?: string; search?: string } } | null)?.from
      navigate(target?.pathname ? `${target.pathname}${target.search ?? ''}` : '/', { replace: true })
    },
  })
  const submit = (event: FormEvent) => {
    event.preventDefault()
    login.mutate()
  }
  return <IdentityFrame title="Вход" description="Войдите в свою рабочую область карт.">
    <form className="identity-form" onSubmit={submit}>
      <label>Логин<input autoFocus autoComplete="username" value={username} onChange={(event) => setUsername(event.target.value)} /></label>
      <label>Пароль<input type="password" autoComplete="current-password" value={password} onChange={(event) => setPassword(event.target.value)} /></label>
      {login.isError && <div className="error-banner" role="alert">{login.error.message}</div>}
      <button className="primary-button" disabled={!username.trim() || !password || login.isPending}>
        <LockKeyhole size={17} />{login.isPending ? 'Входим…' : 'Войти'}
      </button>
    </form>
  </IdentityFrame>
}

export function IdentityFrame({ title, description, children }: { title: string; description: string; children: ReactNode }) {
  return <main className="identity-screen">
    <section className="identity-card">
      <span className="identity-logo"><GitBranch size={25} /></span>
      <p className="eyebrow">Service Interaction Map</p>
      <h1>{title}</h1>
      <p className="muted">{description}</p>
      {children}
    </section>
  </main>
}
