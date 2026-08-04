import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Clock3, History, RotateCcw, ShieldCheck, X } from 'lucide-react'
import { useState } from 'react'
import { ApiError, api } from '../lib/api'
import type { SavedMap, SavedMapAuditAction, SavedMapChangeType } from '../types/api'

export function SavedMapHistoryDialog({ catalogId, map, onClose, onRestored }: {
  catalogId: string
  map: SavedMap
  onClose: () => void
  onRestored: (map: SavedMap) => void
}) {
  const queryClient = useQueryClient()
  const [tab, setTab] = useState<'VERSIONS' | 'ACTIVITY'>('VERSIONS')
  const history = useQuery({
    queryKey: ['saved-map-history', catalogId, map.id],
    queryFn: () => api.savedMapHistory(catalogId, map.id),
  })
  const activity = useQuery({
    queryKey: ['saved-map-activity', catalogId, map.id],
    queryFn: () => api.savedMapActivity(catalogId, map.id),
    enabled: tab === 'ACTIVITY',
  })
  const restore = useMutation({
    mutationFn: (sourceVersion: number) => api.restoreSavedMap(catalogId, map.id, sourceVersion, map.version),
    onSuccess: (updated) => {
      onRestored(updated)
      void queryClient.invalidateQueries({ queryKey: ['saved-maps', catalogId] })
      void queryClient.invalidateQueries({ queryKey: ['saved-map-history', catalogId, map.id] })
      void queryClient.invalidateQueries({ queryKey: ['saved-map-activity', catalogId, map.id] })
    },
  })
  const canRestore = map.currentUserRole !== 'VIEWER'
  const restoreError = restore.error instanceof ApiError ? restore.error : undefined
  const conflict = restoreError?.code === 'SAVED_MAP_VERSION_CONFLICT'

  return <div className="modal-backdrop" role="presentation">
    <section className="action-dialog saved-map-history-dialog" role="dialog" aria-modal="true" aria-labelledby="history-title">
      <button className="icon-button action-dialog__close" onClick={onClose} aria-label="Закрыть"><X size={18} /></button>
      <p className="eyebrow">Совместная работа</p>
      <h2 id="history-title">История «{map.name}»</h2>
      <p className="muted">Каждое сохранение остаётся отдельной неизменяемой версией. Восстановление создаёт новую версию.</p>
      <div className="history-tabs" role="tablist">
        <button className={tab === 'VERSIONS' ? 'is-active' : ''} onClick={() => setTab('VERSIONS')}><History size={16} /> Версии</button>
        <button className={tab === 'ACTIVITY' ? 'is-active' : ''} onClick={() => setTab('ACTIVITY')}><ShieldCheck size={16} /> Аудит</button>
      </div>
      {restore.isError && <div className="error-banner" role="alert">
        {conflict
          ? `Карта уже обновлена до версии ${String(restoreError?.details?.actualVersion ?? 'новее')}. Закройте историю, обновите карту и повторите восстановление.`
          : restore.error.message}
      </div>}
      <div className="history-list">
        {tab === 'VERSIONS' && <>
          {history.isPending && <div className="empty-state">Загружаем версии…</div>}
          {history.isError && <div className="error-banner">{history.error.message}</div>}
          {history.data?.map((version) => <article className="history-entry" key={version.version}>
            <span className="history-entry__icon"><Clock3 size={17} /></span>
            <div><strong>Версия {version.version} · {changeTypeLabel(version.changeType)}</strong>
              <p>{version.changeSummary}</p>
              <small>{version.actorName} · {formatDate(version.createdAt)} · {version.nodeCount} сервисов, {version.edgeCount} связей</small>
            </div>
            {canRestore && version.version !== map.version && <button
              className="secondary-button secondary-button--compact"
              disabled={restore.isPending}
              onClick={() => {
                if (window.confirm(`Восстановить версию ${version.version}? Текущее состояние останется в истории.`)) restore.mutate(version.version)
              }}
            ><RotateCcw size={15} /> Восстановить</button>}
            {version.version === map.version && <span className="history-current">Текущая</span>}
          </article>)}
        </>}
        {tab === 'ACTIVITY' && <>
          {activity.isPending && <div className="empty-state">Загружаем аудит…</div>}
          {activity.isError && <div className="error-banner">{activity.error.message}</div>}
          {activity.data?.map((event) => <article className="history-entry history-entry--audit" key={event.id}>
            <span className="history-entry__icon"><ShieldCheck size={17} /></span>
            <div><strong>{auditLabel(event.action)}</strong>
              <p>{event.details.summary ?? auditDetails(event.action, event.details)}</p>
              <small>{event.actorName} · {formatDate(event.createdAt)}{event.mapVersion ? ` · версия ${event.mapVersion}` : ''}</small>
            </div>
          </article>)}
        </>}
      </div>
      <div className="action-dialog__actions"><button className="secondary-button" onClick={onClose}>Закрыть</button></div>
    </section>
  </div>
}

const formatDate = (value: string) => new Intl.DateTimeFormat('ru-RU', { dateStyle: 'medium', timeStyle: 'short' }).format(new Date(value))

function changeTypeLabel(value: SavedMapChangeType) {
  return ({ CREATED: 'создание', UPDATED: 'изменение', VISIBILITY_CHANGED: 'видимость', RESTORED: 'восстановление', IMPORTED: 'перенос' })[value]
}

function auditLabel(value: SavedMapAuditAction) {
  return ({ CREATED: 'Карта создана', UPDATED: 'Карта изменена', RESTORED: 'Версия восстановлена', VISIBILITY_CHANGED: 'Видимость изменена', MEMBER_GRANTED: 'Доступ выдан', MEMBER_ROLE_CHANGED: 'Роль изменена', MEMBER_REMOVED: 'Доступ отозван', DELETED: 'Карта удалена' })[value]
}

function auditDetails(action: SavedMapAuditAction, details: Record<string, string>) {
  if (action === 'MEMBER_GRANTED' || action === 'MEMBER_ROLE_CHANGED') return `${details.user ?? 'Пользователь'} · ${details.role ?? ''}`
  if (action === 'MEMBER_REMOVED') return details.user ?? 'Пользователь'
  return 'Действие зафиксировано'
}
