import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { ArrowLeft, FolderKey, Pencil, Shield, Trash2, UserPlus, Users, X } from 'lucide-react'
import { useEffect, useState, type FormEvent } from 'react'
import { Link, Navigate, useSearchParams } from 'react-router-dom'
import { useAuth } from '../auth/authState'
import { api } from '../lib/api'
import type { CatalogRole, LocalUser, UserRole } from '../types/api'

export function UsersPage() {
  const { session } = useAuth()
  const [searchParams] = useSearchParams()
  const requestedReturnTo = searchParams.get('returnTo')
  const returnTo = requestedReturnTo?.startsWith('/catalogs/') ? requestedReturnTo : '/'
  const queryClient = useQueryClient()
  const [createOpen, setCreateOpen] = useState(false)
  const [editingUser, setEditingUser] = useState<LocalUser | null>(null)
  const users = useQuery({ queryKey: ['users'], queryFn: api.users, enabled: session?.user?.role === 'ADMIN' })
  const refreshUsers = () => void queryClient.invalidateQueries({ queryKey: ['users'] })
  if (session?.user?.role !== 'ADMIN') return <Navigate to="/" replace />

  return <main className="users-screen">
    <header className="users-header">
      <div><p className="eyebrow">Администрирование</p><h1>Пользователи</h1><p className="muted">Аккаунты, системные полномочия и доступ к каталогам.</p></div>
      <div className="users-header__actions"><Link className="secondary-button" to={returnTo}><ArrowLeft size={17} />{returnTo === '/' ? 'К каталогам' : 'Вернуться в каталог'}</Link><button className="primary-button" onClick={() => setCreateOpen(true)}><UserPlus size={17} />Добавить</button></div>
    </header>
    <section className="content-card users-content">
      {users.isPending && <div className="empty-state">Загружаем пользователей…</div>}
      {users.isError && <div className="error-banner">{users.error.message}</div>}
      <div className="users-list">{users.data?.map((user) => <article className="user-row" key={user.id}>
        <span className="user-avatar">{user.displayName.trim().slice(0, 1).toUpperCase()}</span>
        <div><strong>{user.displayName}</strong><small>@{user.username}{user.id === session.user?.id ? ' · вы' : ''}</small></div>
        <span className={`role-badge role-badge--${user.role.toLowerCase()}`}>{user.role === 'ADMIN' ? <><Shield size={14} />Администратор</> : <><Users size={14} />Пользователь</>}</span>
        <span className={`user-status ${user.enabled ? '' : 'user-status--disabled'}`}>{user.enabled ? 'Активен' : 'Отключён'}</span>
        <button className="secondary-button secondary-button--compact" onClick={() => setEditingUser(user)}><Pencil size={15} />Изменить</button>
      </article>)}</div>
    </section>
    {createOpen && <CreateUserDialog onClose={() => setCreateOpen(false)} onCreated={() => { setCreateOpen(false); refreshUsers() }} />}
    {editingUser && <EditUserDialog user={editingUser} currentUserId={session.user.id} onClose={() => setEditingUser(null)} onChanged={() => { refreshUsers() }} onDeleted={() => { setEditingUser(null); refreshUsers() }} />}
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
      <button className="icon-button action-dialog__close" onClick={onClose} aria-label="Закрыть"><X size={18} /></button>
      <p className="eyebrow">Локальный аккаунт</p><h2 id="create-user-title">Новый пользователь</h2>
      <form className="identity-form" onSubmit={submit}>
        <label>Логин<input autoFocus required minLength={3} maxLength={64} value={username} onChange={(event) => setUsername(event.target.value)} /></label>
        <label>Отображаемое имя<input required maxLength={120} value={displayName} onChange={(event) => setDisplayName(event.target.value)} /></label>
        <label>Временный пароль<input required type="password" minLength={12} maxLength={128} value={password} onChange={(event) => setPassword(event.target.value)} /></label>
        <label>Системная роль<select value={role} onChange={(event) => setRole(event.target.value as UserRole)}><option value="USER">Пользователь</option><option value="ADMIN">Администратор</option></select></label>
        {create.isError && <div className="error-banner" role="alert">{create.error.message}</div>}
        <div className="action-dialog__actions"><button className="secondary-button" type="button" onClick={onClose}>Отмена</button><button className="primary-button" disabled={username.length < 3 || !displayName.trim() || password.length < 12 || create.isPending}>{create.isPending ? 'Создаём…' : 'Создать'}</button></div>
      </form>
    </section>
  </div>
}

function EditUserDialog({ user, currentUserId, onClose, onChanged, onDeleted }: {
  user: LocalUser
  currentUserId: string
  onClose: () => void
  onChanged: () => void
  onDeleted: () => void
}) {
  const { refresh } = useAuth()
  const queryClient = useQueryClient()
  const [currentUser, setCurrentUser] = useState(user)
  const [username, setUsername] = useState(user.username)
  const [displayName, setDisplayName] = useState(user.displayName)
  const [password, setPassword] = useState('')
  const [role, setRole] = useState<UserRole>(user.role)
  const [enabled, setEnabled] = useState(user.enabled)
  const isSelf = currentUser.id === currentUserId
  useEffect(() => {
    setCurrentUser(user); setUsername(user.username); setDisplayName(user.displayName); setRole(user.role); setEnabled(user.enabled); setPassword('')
  }, [user])

  const access = useQuery({ queryKey: ['user-catalog-access', currentUser.id], queryFn: () => api.userCatalogAccess(currentUser.id) })
  const update = useMutation({
    mutationFn: () => api.updateUser(currentUser.id, { username, displayName, role, enabled, ...(password ? { password } : {}) }),
    onSuccess: async (updated) => {
      setCurrentUser(updated); setPassword(''); onChanged()
      void queryClient.invalidateQueries({ queryKey: ['user-catalog-access', updated.id] })
      if (isSelf) await refresh()
    },
  })
  const changeCatalogRole = useMutation({
    mutationFn: async ({ catalogId, nextRole }: { catalogId: string; nextRole: CatalogRole | null }) => {
      if (nextRole) await api.setCatalogMember(catalogId, { username: currentUser.username, role: nextRole })
      else await api.removeCatalogMember(catalogId, currentUser.id)
    },
    onSuccess: () => void queryClient.invalidateQueries({ queryKey: ['user-catalog-access', currentUser.id] }),
  })
  const remove = useMutation({
    mutationFn: () => api.deleteUser(currentUser.id),
    onSuccess: onDeleted,
  })
  const submit = (event: FormEvent) => { event.preventDefault(); update.mutate() }
  const confirmDelete = () => {
    if (window.confirm(`Удалить пользователя «${currentUser.displayName}»? Его доступы будут отозваны, а единоличное владение передано вам.`)) remove.mutate()
  }
  const error = update.error ?? access.error ?? changeCatalogRole.error ?? remove.error

  return <div className="modal-backdrop" role="presentation">
    <section className="action-dialog user-edit-dialog" role="dialog" aria-modal="true" aria-labelledby="edit-user-title">
      <button className="icon-button action-dialog__close" onClick={onClose} aria-label="Закрыть"><X size={18} /></button>
      <p className="eyebrow">Управление аккаунтом</p><h2 id="edit-user-title">{currentUser.displayName}</h2><p className="muted">Изменения полномочий и блокировка применяются к активной сессии пользователя сразу.</p>
      {error && <div className="error-banner" role="alert">{error.message}</div>}
      <form className="identity-form user-edit-form" onSubmit={submit}>
        <div className="user-edit-fields">
          <label>Логин<input required minLength={3} maxLength={64} value={username} onChange={(event) => setUsername(event.target.value)} /></label>
          <label>Отображаемое имя<input required maxLength={120} value={displayName} onChange={(event) => setDisplayName(event.target.value)} /></label>
          <label>Новый пароль<input type="password" minLength={12} maxLength={128} value={password} onChange={(event) => setPassword(event.target.value)} placeholder="Оставьте пустым, чтобы не менять" /></label>
          <label>Системная роль<select value={role} disabled={isSelf} onChange={(event) => setRole(event.target.value as UserRole)}><option value="USER">Пользователь</option><option value="ADMIN">Администратор</option></select></label>
        </div>
        <label className="toggle-field"><input type="checkbox" checked={enabled} disabled={isSelf} onChange={(event) => setEnabled(event.target.checked)} /><span><strong>Аккаунт активен</strong><small>{isSelf ? 'Нельзя отключить собственный аккаунт' : 'Отключённый пользователь будет немедленно выведен из системы'}</small></span></label>
        <div className="user-edit-actions"><button className="primary-button" disabled={!username.trim() || !displayName.trim() || (password.length > 0 && password.length < 12) || update.isPending}>{update.isPending ? 'Сохраняем…' : 'Сохранить аккаунт'}</button><button className="secondary-button secondary-button--danger" type="button" disabled={isSelf || remove.isPending} onClick={confirmDelete}><Trash2 size={16} />Удалить</button></div>
      </form>

      <section className="user-catalog-access">
        <div className="user-access-heading"><div><p className="eyebrow">Каталоги</p><h3>Доступ и полномочия</h3></div><FolderKey size={20} /></div>
        {currentUser.role === 'ADMIN' && <p className="field-hint">Администратор наследует роль владельца во всех каталогах. Чтобы настроить отдельные доступы, сначала смените системную роль на «Пользователь» и сохраните.</p>}
        {access.isPending && <div className="empty-state empty-state--compact">Загружаем каталоги…</div>}
        <div className="user-catalog-list">{access.data?.map((item) => <div className="user-catalog-row" key={item.catalogId}>
          <div><strong>{item.name || item.catalogId}</strong><small>{item.name ? item.catalogId : 'Каталог'}</small></div>
          <select aria-label={`Доступ к ${item.name || item.catalogId}`} value={item.role ?? 'NONE'} disabled={item.inherited || changeCatalogRole.isPending} onChange={(event) => changeCatalogRole.mutate({ catalogId: item.catalogId, nextRole: event.target.value === 'NONE' ? null : event.target.value as CatalogRole })}>
            <option value="NONE">Нет доступа</option><option value="VIEWER">Просмотр</option><option value="EDITOR">Редактор</option><option value="OWNER">Владелец</option>
          </select>
        </div>)}</div>
      </section>
      <div className="action-dialog__actions"><button className="secondary-button" onClick={onClose}>Закрыть</button></div>
    </section>
  </div>
}
