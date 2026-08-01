import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { LockKeyhole, Shield, Trash2, UserPlus, UsersRound, X } from 'lucide-react'
import { useEffect, useState, type FormEvent } from 'react'
import { api } from '../lib/api'
import type { SavedMap, SavedMapRole, SavedMapVisibility } from '../types/api'

const roleLabels: Record<SavedMapRole, string> = {
  VIEWER: 'Просмотр',
  EDITOR: 'Редактор',
  OWNER: 'Владелец',
}

export function SavedMapAccessDialog({ map, catalogId, sharingEnabled, onClose, onMapUpdated }: {
  map: SavedMap
  catalogId: string
  sharingEnabled: boolean
  onClose: () => void
  onMapUpdated: (map: SavedMap) => void
}) {
  const queryClient = useQueryClient()
  const [currentMap, setCurrentMap] = useState(map)
  const [username, setUsername] = useState('')
  const [role, setRole] = useState<SavedMapRole>('VIEWER')
  useEffect(() => setCurrentMap(map), [map])

  const members = useQuery({
    queryKey: ['saved-map-members', catalogId, map.id],
    queryFn: () => api.savedMapMembers(catalogId, map.id),
    enabled: sharingEnabled,
  })
  const visibility = useMutation({
    mutationFn: (value: SavedMapVisibility) => api.setSavedMapVisibility(catalogId, map.id, value, currentMap.version),
    onSuccess: (updated) => {
      setCurrentMap(updated)
      onMapUpdated(updated)
      void queryClient.invalidateQueries({ queryKey: ['saved-maps', catalogId] })
    },
  })
  const saveMember = useMutation({
    mutationFn: () => api.setSavedMapMember(catalogId, map.id, { username: username.trim(), role }),
    onSuccess: () => {
      setUsername('')
      void queryClient.invalidateQueries({ queryKey: ['saved-map-members', catalogId, map.id] })
    },
  })
  const removeMember = useMutation({
    mutationFn: (userId: string) => api.removeSavedMapMember(catalogId, map.id, userId),
    onSuccess: () => void queryClient.invalidateQueries({ queryKey: ['saved-map-members', catalogId, map.id] }),
  })
  const submit = (event: FormEvent) => { event.preventDefault(); saveMember.mutate() }
  const error = visibility.error ?? saveMember.error ?? removeMember.error

  return <div className="modal-backdrop" role="presentation">
    <section className="action-dialog saved-map-access-dialog" role="dialog" aria-modal="true" aria-labelledby="map-access-title">
      <button className="icon-button action-dialog__close" onClick={onClose} aria-label="Закрыть"><X size={18} /></button>
      <p className="eyebrow">Совместная работа</p>
      <h2 id="map-access-title">Доступ к «{currentMap.name}»</h2>
      <p className="muted">Видимость задаёт базовый доступ, а персональная роль может дать больше прав.</p>

      <div className="map-visibility-options">
        <button className={currentMap.visibility === 'PRIVATE' ? 'is-selected' : ''} disabled={visibility.isPending} onClick={() => visibility.mutate('PRIVATE')}>
          <LockKeyhole size={19} /><span><strong>Личная</strong><small>Только владельцы и приглашённые</small></span>
        </button>
        <button className={currentMap.visibility === 'SHARED' ? 'is-selected' : ''} disabled={visibility.isPending} onClick={() => visibility.mutate('SHARED')}>
          <UsersRound size={19} /><span><strong>Общая</strong><small>Всем участникам каталога — просмотр</small></span>
        </button>
      </div>

      {error && <div className="error-banner" role="alert">{error.message}</div>}

      {sharingEnabled && <>
        <form className="map-member-form" onSubmit={submit}>
          <label>Логин<input required value={username} onChange={(event) => setUsername(event.target.value)} placeholder="ivan.petrov" /></label>
          <label>Роль<select value={role} onChange={(event) => setRole(event.target.value as SavedMapRole)}><option value="VIEWER">Просмотр</option><option value="EDITOR">Редактор</option><option value="OWNER">Владелец</option></select></label>
          <button className="primary-button primary-button--compact" disabled={!username.trim() || saveMember.isPending}><UserPlus size={16} />Добавить</button>
        </form>
        <div className="map-members-list">
          {members.isPending && <div className="empty-state">Загружаем участников…</div>}
          {members.data?.map((member) => <div className="member-row" key={member.userId}>
            <span className="user-avatar">{member.displayName.slice(0, 1).toUpperCase()}</span>
            <div><strong>{member.displayName}</strong><small>@{member.username}</small></div>
            <span className={`catalog-role catalog-role--${member.role.toLowerCase()}`}>{member.role === 'OWNER' && <Shield size={13} />}{roleLabels[member.role]}</span>
            <button className="icon-button icon-button--danger" title="Убрать доступ" disabled={removeMember.isPending} onClick={() => removeMember.mutate(member.userId)}><Trash2 size={16} /></button>
          </div>)}
        </div>
      </>}
      {!sharingEnabled && <p className="field-hint">Локальный режим без аккаунтов: доступ пользователей не настраивается, но видимость сохранится для будущего многопользовательского запуска.</p>}
      <div className="action-dialog__actions"><button className="primary-button" onClick={onClose}>Готово</button></div>
    </section>
  </div>
}
