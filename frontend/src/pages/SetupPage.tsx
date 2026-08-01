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
      <label>Логин<input aria-label="Логин" autoFocus required autoComplete="username" minLength={3} maxLength={64} pattern="[A-Za-z0-9][A-Za-z0-9._-]{2,63}" value={username} onChange={(event) => setUsername(event.target.value)} placeholder="например, ivan.petrov" /><small className="field-hint">3–64 символа: латинские буквы, цифры, точка, дефис или подчёркивание.</small></label>
      <label>Отображаемое имя<input required maxLength={120} value={displayName} onChange={(event) => setDisplayName(event.target.value)} placeholder="Иван Петров" /></label>
      <label>Пароль<input aria-label="Пароль" type="password" required autoComplete="new-password" minLength={12} maxLength={128} aria-describedby="setup-password-hint" value={password} onChange={(event) => setPassword(event.target.value)} /><small className="field-hint" id="setup-password-hint">Не менее 12 символов; пароль не должен содержать логин.</small></label>
      <label>Повторите пароль<input type="password" required autoComplete="new-password" minLength={12} maxLength={128} value={confirmation} onChange={(event) => setConfirmation(event.target.value)} /></label>
      {mismatch && <div className="field-error">Пароли не совпадают.</div>}
      {setup.isError && <div className="error-banner" role="alert">{setup.error.message}</div>}
      <button className="primary-button" disabled={setup.isPending}>
        <ShieldCheck size={17} />{setup.isPending ? 'Создаём…' : 'Создать администратора'}
      </button>
    </form>
  </IdentityFrame>
}
