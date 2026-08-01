import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { ArrowLeft, Shield, UserPlus, Users } from 'lucide-react'
import { useState, type FormEvent } from 'react'
import { Link, Navigate, useSearchParams } from 'react-router-dom'
import { useAuth } from '../auth/authState'
import { api } from '../lib/api'
import type { UserRole } from '../types/api'

export function UsersPage() {
  const { session } = useAuth()
  const [searchParams] = useSearchParams()
  const requestedReturnTo = searchParams.get('returnTo')
  const returnTo = requestedReturnTo?.startsWith('/catalogs/') ? requestedReturnTo : '/'
  const queryClient = useQueryClient()
  const [open, setOpen] = useState(false)
  const users = useQuery({ queryKey: ['users'], queryFn: api.users, enabled: session?.user?.role === 'ADMIN' })
  if (session?.user?.role !== 'ADMIN') return <Navigate to="/" replace />
  return <main className="users-screen">
    <header className="users-header">
      <div><p className="eyebrow">Администрирование</p><h1>Пользователи</h1><p className="muted">Локальные аккаунты и доступ к личным рабочим картам.</p></div>
      <div className="users-header__actions"><Link className="secondary-button" to={returnTo}><ArrowLeft size={17} />{returnTo === '/' ? 'К каталогам' : 'Вернуться в каталог'}</Link><button className="primary-button" onClick={() => setOpen(true)}><UserPlus size={17} />Добавить</button></div>
    </header>
    <section className="content-card users-content">
      {users.isPending && <div className="empty-state">Загружаем пользователей…</div>}
      {users.isError && <div className="error-banner">{users.error.message}</div>}
      <div className="users-list">
        {users.data?.map((user) => <article className="user-row" key={user.id}>
          <span className="user-avatar">{user.displayName.trim().slice(0, 1).toUpperCase()}</span>
          <div><strong>{user.displayName}</strong><small>@{user.username}</small></div>
          <span className={`role-badge role-badge--${user.role.toLowerCase()}`}>{user.role === 'ADMIN' ? <><Shield size={14} />Администратор</> : <><Users size={14} />Пользователь</>}</span>
          <span className="user-status">{user.enabled ? 'Активен' : 'Отключён'}</span>
        </article>)}
      </div>
    </section>
    {open && <CreateUserDialog onClose={() => setOpen(false)} onCreated={() => {
      setOpen(false)
      void queryClient.invalidateQueries({ queryKey: ['users'] })
    }} />}
  </main>
}

function CreateUserDialog({ onClose, onCreated }: { onClose: () => void; onCreated: () => void }) {
  const [username, setUsername] = useState('')
  const [displayName, setDisplayName] = useState('')
  const [password, setPassword] = useState('')
  const [role, setRole] = useState<UserRole>('USER')
  const create = useMutation({ mutationFn: () => api.createUser({ username, displayName, password, role }), onSuccess: onCreated })
  const submit = (event: FormEvent) => { event.preventDefault(); create.mutate() }
  return <div className="modal-backdrop" role="presentation">
    <section className="action-dialog user-dialog" role="dialog" aria-modal="true" aria-labelledby="create-user-title">
      <p className="eyebrow">Локальный аккаунт</p><h2 id="create-user-title">Новый пользователь</h2>
      <form className="identity-form" onSubmit={submit}>
        <label>Логин<input autoFocus minLength={3} maxLength={64} value={username} onChange={(event) => setUsername(event.target.value)} /></label>
        <label>Отображаемое имя<input maxLength={120} value={displayName} onChange={(event) => setDisplayName(event.target.value)} /></label>
        <label>Временный пароль<input type="password" minLength={12} maxLength={128} value={password} onChange={(event) => setPassword(event.target.value)} /></label>
        <label>Роль<select value={role} onChange={(event) => setRole(event.target.value as UserRole)}><option value="USER">Пользователь</option><option value="ADMIN">Администратор</option></select></label>
        {create.isError && <div className="error-banner" role="alert">{create.error.message}</div>}
        <div className="action-dialog__actions"><button className="secondary-button" type="button" onClick={onClose}>Отмена</button><button className="primary-button" disabled={username.length < 3 || !displayName.trim() || password.length < 12 || create.isPending}>{create.isPending ? 'Создаём…' : 'Создать'}</button></div>
      </form>
    </section>
  </div>
}
