import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Trash2, UserPlus, Users } from 'lucide-react'
import { useState, type FormEvent } from 'react'
import { Navigate, useParams } from 'react-router-dom'
import { useAuth } from '../auth/authState'
import { AppShell } from '../components/AppShell'
import { UserSelect } from '../components/UserSelect'
import { api } from '../lib/api'
import type { CatalogRole } from '../types/api'

export function CatalogAccessPage() {
  const { catalogId = '' } = useParams()
  const { session } = useAuth()
  const queryClient = useQueryClient()
  const [username, setUsername] = useState('')
  const [role, setRole] = useState<CatalogRole>('VIEWER')
  const status = useQuery({ queryKey: ['catalog-status', catalogId], queryFn: () => api.status(catalogId), enabled: Boolean(catalogId) })
  const canManage = status.data?.role === 'OWNER'
  const members = useQuery({ queryKey: ['catalog-members', catalogId], queryFn: () => api.catalogMembers(catalogId), enabled: canManage })
  const candidates = useQuery({ queryKey: ['catalog-member-candidates', catalogId], queryFn: () => api.catalogMemberCandidates(catalogId), enabled: canManage })
  const invalidateMembers = () => {
    void queryClient.invalidateQueries({ queryKey: ['catalog-members', catalogId] })
    void queryClient.invalidateQueries({ queryKey: ['catalog-member-candidates', catalogId] })
  }
  const save = useMutation({
    mutationFn: (values?: { username: string; role: CatalogRole }) => api.setCatalogMember(catalogId, values ?? { username, role }),
    onSuccess: () => { setUsername(''); invalidateMembers() },
  })
  const remove = useMutation({
    mutationFn: (userId: string) => api.removeCatalogMember(catalogId, userId),
    onSuccess: invalidateMembers,
  })
  const submit = (event: FormEvent) => { event.preventDefault(); save.mutate({ username, role }) }
  const memberIds = new Set(members.data?.map((member) => member.userId) ?? [])
  const availableUsers = candidates.data?.filter((user) => !memberIds.has(user.id)) ?? []
  const error = members.error ?? candidates.error ?? save.error ?? remove.error

  if (session?.user?.id === 'local-development' || (status.data && !canManage)) {
    return <Navigate to={`/catalogs/${catalogId}/map`} replace />
  }

  return <AppShell catalogId={catalogId} title="Доступ к каталогу">
    <section className="access-layout">
      <article className="content-card access-add-card">
        <p className="eyebrow">Новый участник</p><h2>Выдать доступ</h2>
        <p className="muted">Выберите существующий локальный аккаунт и его полномочия в каталоге.</p>
        <form className="identity-form" onSubmit={submit}>
          <UserSelect users={availableUsers} value={username} onChange={setUsername} disabled={candidates.isPending} />
          <label>Роль<select value={role} onChange={(event) => setRole(event.target.value as CatalogRole)}><option value="VIEWER">Просмотр</option><option value="EDITOR">Редактор</option><option value="OWNER">Владелец</option></select></label>
          <button className="primary-button" disabled={!username || save.isPending}><UserPlus size={17} />{save.isPending ? 'Сохраняем…' : 'Выдать доступ'}</button>
          {!candidates.isPending && availableUsers.length === 0 && <span className="field-hint">Все активные пользователи уже добавлены в каталог.</span>}
        </form>
      </article>
      <article className="content-card access-members-card">
        <div className="access-card-title"><div><p className="eyebrow">Участники</p><h2>Права пользователей</h2></div><Users size={22} /></div>
        {members.isPending && <div className="empty-state">Загружаем участников…</div>}
        {error && <div className="error-banner" role="alert">{error.message}</div>}
        <div className="members-list">{members.data?.map((member) => <div className="member-row" key={member.userId}>
          <span className="user-avatar">{member.displayName.slice(0, 1).toUpperCase()}</span>
          <div><strong>{member.displayName}</strong><small>@{member.username}</small></div>
          <select className="member-role-select" aria-label={`Роль ${member.username}`} value={member.role} disabled={save.isPending} onChange={(event) => save.mutate({ username: member.username, role: event.target.value as CatalogRole })}>
            <option value="VIEWER">Просмотр</option><option value="EDITOR">Редактор</option><option value="OWNER">Владелец</option>
          </select>
          <button className="icon-button icon-button--danger" title="Убрать доступ" disabled={remove.isPending} onClick={() => remove.mutate(member.userId)}><Trash2 size={16} /></button>
        </div>)}</div>
      </article>
    </section>
  </AppShell>
}
