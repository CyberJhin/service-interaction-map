import { useMutation } from '@tanstack/react-query'
import { ShieldCheck } from 'lucide-react'
import { useState, type FormEvent } from 'react'
import { useNavigate } from 'react-router-dom'
import { useAuth } from '../auth/authState'
import { api } from '../lib/api'
import { IdentityFrame } from './LoginPage'

export function SetupPage() {
  const navigate = useNavigate()
  const { refresh } = useAuth()
  const [username, setUsername] = useState('')
  const [displayName, setDisplayName] = useState('')
  const [password, setPassword] = useState('')
  const [confirmation, setConfirmation] = useState('')
  const setup = useMutation({
    mutationFn: () => api.setupLocalAccount({ username, displayName, password }),
    onSuccess: async () => { await refresh(); navigate('/', { replace: true }) },
  })
  const submit = (event: FormEvent) => {
    event.preventDefault()
    if (password === confirmation) setup.mutate()
  }
  const mismatch = confirmation.length > 0 && password !== confirmation
  return <IdentityFrame title="Создание администратора" description="Это выполняется один раз. Старые сохранённые карты перейдут первому администратору.">
    <form className="identity-form" onSubmit={submit}>
      <label>Логин<input autoFocus autoComplete="username" minLength={3} maxLength={64} value={username} onChange={(event) => setUsername(event.target.value)} placeholder="например, ivan.petrov" /></label>
      <label>Отображаемое имя<input maxLength={120} value={displayName} onChange={(event) => setDisplayName(event.target.value)} placeholder="Иван Петров" /></label>
      <label>Пароль<input type="password" autoComplete="new-password" minLength={12} value={password} onChange={(event) => setPassword(event.target.value)} /></label>
      <label>Повторите пароль<input type="password" autoComplete="new-password" value={confirmation} onChange={(event) => setConfirmation(event.target.value)} /></label>
      {mismatch && <div className="field-error">Пароли не совпадают.</div>}
      {setup.isError && <div className="error-banner" role="alert">{setup.error.message}</div>}
      <button className="primary-button" disabled={!username.trim() || !displayName.trim() || password.length < 12 || mismatch || setup.isPending}>
        <ShieldCheck size={17} />{setup.isPending ? 'Создаём…' : 'Создать администратора'}
      </button>
    </form>
  </IdentityFrame>
}
