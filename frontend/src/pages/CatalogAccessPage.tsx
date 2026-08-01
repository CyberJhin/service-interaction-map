import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Shield, Trash2, UserPlus, Users } from 'lucide-react'
import { useState, type FormEvent } from 'react'
import { Navigate, useParams } from 'react-router-dom'
import { AppShell } from '../components/AppShell'
import { useAuth } from '../auth/authState'
import { api } from '../lib/api'
import type { CatalogRole } from '../types/api'

const roleLabels: Record<CatalogRole, string> = { VIEWER: 'Просмотр', EDITOR: 'Редактор', OWNER: 'Владелец' }

export function CatalogAccessPage() {
  const { catalogId = '' } = useParams()
  const { session } = useAuth()
  const queryClient = useQueryClient()
  const [username, setUsername] = useState('')
  const [role, setRole] = useState<CatalogRole>('VIEWER')
  const status = useQuery({ queryKey: ['catalog-status', catalogId], queryFn: () => api.status(catalogId), enabled: Boolean(catalogId) })
  const members = useQuery({ queryKey: ['catalog-members', catalogId], queryFn: () => api.catalogMembers(catalogId), enabled: status.data?.role === 'OWNER' })
  const save = useMutation({
    mutationFn: () => api.setCatalogMember(catalogId, { username: username.trim(), role }),
    onSuccess: () => { setUsername(''); void queryClient.invalidateQueries({ queryKey: ['catalog-members', catalogId] }) },
  })
  const remove = useMutation({
    mutationFn: (userId: string) => api.removeCatalogMember(catalogId, userId),
    onSuccess: () => void queryClient.invalidateQueries({ queryKey: ['catalog-members', catalogId] }),
  })
  const submit = (event: FormEvent) => { event.preventDefault(); save.mutate() }
  if (session?.user?.id === 'local-development' || (status.data && status.data.role !== 'OWNER')) {
    return <Navigate to={`/catalogs/${catalogId}/map`} replace />
  }
  return <AppShell catalogId={catalogId} title="Доступ к каталогу">
    <section className="access-layout">
      <article className="content-card access-add-card"><p className="eyebrow">Новый участник</p><h2>Выдать доступ</h2><p className="muted">Укажите точный логин локального пользователя.</p>
        <form className="identity-form" onSubmit={submit}><label>Логин<input required value={username} onChange={(event) => setUsername(event.target.value)} placeholder="ivan.petrov" /></label><label>Роль<select value={role} onChange={(event) => setRole(event.target.value as CatalogRole)}><option value="VIEWER">Просмотр</option><option value="EDITOR">Редактор</option><option value="OWNER">Владелец</option></select></label>{save.isError && <div className="error-banner">{save.error.message}</div>}<button className="primary-button" disabled={!username.trim() || save.isPending}><UserPlus size={17} />{save.isPending ? 'Сохраняем…' : 'Выдать доступ'}</button></form>
      </article>
      <article className="content-card access-members-card"><div className="access-card-title"><div><p className="eyebrow">Участники</p><h2>Права пользователей</h2></div><Users size={22} /></div>
        {members.isPending && <div className="empty-state">Загружаем участников…</div>}
        {members.isError && <div className="error-banner">{members.error.message}</div>}
        {remove.isError && <div className="error-banner">{remove.error.message}</div>}
        <div className="members-list">{members.data?.map((member) => <div className="member-row" key={member.userId}><span className="user-avatar">{member.displayName.slice(0, 1).toUpperCase()}</span><div><strong>{member.displayName}</strong><small>@{member.username}</small></div><span className={`catalog-role catalog-role--${member.role.toLowerCase()}`}>{member.role === 'OWNER' && <Shield size={13} />}{roleLabels[member.role]}</span><button className="icon-button icon-button--danger" title="Убрать доступ" disabled={remove.isPending} onClick={() => remove.mutate(member.userId)}><Trash2 size={16} /></button></div>)}</div>
      </article>
    </section>
  </AppShell>
}
