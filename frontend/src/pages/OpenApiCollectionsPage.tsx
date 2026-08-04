import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Ban, ChevronRight, Play, RefreshCw } from 'lucide-react'
import { useEffect, useState } from 'react'
import { Navigate } from 'react-router-dom'
import { AdminShell } from '../components/AdminShell'
import { useAuth } from '../auth/authState'
import { api } from '../lib/api'
import type { OpenApiCollection, OpenApiCollectionStatus } from '../types/api'

const activeStatuses: OpenApiCollectionStatus[] = ['QUEUED', 'RUNNING', 'CANCEL_REQUESTED']

export function OpenApiCollectionsPage() {
  const { session } = useAuth()
  const queryClient = useQueryClient()
  const [catalogId, setCatalogId] = useState('')
  const [selectedId, setSelectedId] = useState<string | null>(null)
  const catalogs = useQuery({ queryKey: ['catalogs'], queryFn: api.catalogs, enabled: session?.user?.role === 'ADMIN' })
  useEffect(() => { if (!catalogId && catalogs.data?.length) setCatalogId(catalogs.data[0].catalogId) }, [catalogId, catalogs.data])
  const collections = useQuery({
    queryKey: ['openapi-collections'], queryFn: () => api.openApiCollections(), enabled: session?.user?.role === 'ADMIN',
    refetchInterval: (query) => query.state.data?.some((item) => activeStatuses.includes(item.status)) ? 1500 : false,
  })
  const details = useQuery({
    queryKey: ['openapi-collection', selectedId], queryFn: () => api.openApiCollection(selectedId!), enabled: Boolean(selectedId),
    refetchInterval: (query) => query.state.data && activeStatuses.includes(query.state.data.collection.status) ? 1200 : false,
  })
  const refresh = () => {
    void queryClient.invalidateQueries({ queryKey: ['openapi-collections'] })
    if (selectedId) void queryClient.invalidateQueries({ queryKey: ['openapi-collection', selectedId] })
  }
  const start = useMutation({ mutationFn: () => api.startOpenApiCollection(catalogId), onSuccess: (value) => { setSelectedId(value.id); refresh() } })
  const retry = useMutation({ mutationFn: (id: string) => api.retryOpenApiCollectionErrors(id), onSuccess: (value) => { setSelectedId(value.id); refresh() } })
  const cancel = useMutation({ mutationFn: (id: string) => api.cancelOpenApiCollection(id), onSuccess: refresh })
  if (session?.user?.role !== 'ADMIN') return <Navigate to="/" replace />

  return <AdminShell title="Журнал сборов" description="Неизменяемые OpenAPI-snapshot, прогресс и диагностика по каждому сервису." actions={<><select className="admin-catalog-select" value={catalogId} onChange={(event) => setCatalogId(event.target.value)}>{catalogs.data?.map((catalog) => <option key={catalog.catalogId} value={catalog.catalogId}>{catalog.name || catalog.catalogId}</option>)}</select><button className="primary-button" disabled={!catalogId || start.isPending} onClick={() => start.mutate()}><Play size={16} />Запустить сбор</button></>}>
    {(collections.error || start.error || retry.error || cancel.error) && <div className="error-banner">{(collections.error ?? start.error ?? retry.error ?? cancel.error)?.message}</div>}
    <div className="openapi-journal-grid">
      <section className="content-card openapi-collection-list">
        {collections.isPending && <div className="empty-state">Загружаем журнал…</div>}
        {!collections.isPending && collections.data?.length === 0 && <div className="empty-state"><strong>Сборы ещё не запускались</strong><span>Выберите каталог и запустите первый snapshot.</span></div>}
        {collections.data?.map((item) => <button key={item.id} className={`openapi-collection-row ${selectedId === item.id ? 'is-selected' : ''}`} onClick={() => setSelectedId(item.id)}>
          <StatusDot status={item.status} /><div><strong>Сбор #{item.number} · {item.catalogId}</strong><span>{statusLabel(item.status)} · {item.counts.processed} из {item.counts.total}</span><small>{new Intl.DateTimeFormat('ru-RU', { dateStyle: 'short', timeStyle: 'short' }).format(new Date(item.createdAt))} · {item.requestedByName}</small></div><ChevronRight size={17} />
        </button>)}
      </section>
      <section className="content-card openapi-collection-details">
        {!selectedId && <div className="empty-state">Выберите сбор слева, чтобы увидеть результаты.</div>}
        {details.isPending && selectedId && <div className="empty-state">Загружаем результаты…</div>}
        {details.data && <><header className="openapi-card-heading"><div><p className="eyebrow">Snapshot #{details.data.collection.number}</p><h2>{statusLabel(details.data.collection.status)}</h2><p className="muted">Версия каталога: {details.data.collection.catalogRevisionId}</p></div><div className="openapi-detail-actions">{activeStatuses.includes(details.data.collection.status) && <button className="secondary-button secondary-button--compact" disabled={cancel.isPending} onClick={() => cancel.mutate(details.data.collection.id)}><Ban size={15} />Остановить</button>}{details.data.collection.counts.processed > details.data.collection.counts.success && !activeStatuses.includes(details.data.collection.status) && <button className="secondary-button secondary-button--compact" disabled={retry.isPending} onClick={() => retry.mutate(details.data.collection.id)}><RefreshCw size={15} />Повторить ошибки</button>}</div></header>
          <CollectionStats collection={details.data.collection} />
          <div className="openapi-service-results">{details.data.services.map((service) => <details key={service.serviceId}><summary><StatusDot status={service.status} /><span><strong>{service.serviceId}</strong><small>{serviceStatusLabel(service.status)}{service.operationCount || service.schemaCount ? ` · ${service.operationCount} операций · ${service.schemaCount} DTO` : ''}</small></span><ChevronRight size={15} /></summary><div className="openapi-attempts">{service.usedSourceId && <div><strong>Использованный источник</strong><span>{service.usedSourceId} · {service.usedSourceKind}</span>{service.documentReceivedAt && <small>Получено: {new Intl.DateTimeFormat('ru-RU', { dateStyle: 'short', timeStyle: 'medium' }).format(new Date(service.documentReceivedAt))}</small>}</div>}{service.attempts.map((attempt, index) => <div key={`${attempt.sourceId}-${index}`}><strong>{index + 1}. {attempt.sourceId}</strong><code>{attempt.url}</code><span>{attempt.httpStatus ? `HTTP ${attempt.httpStatus}` : attempt.status} · {attempt.durationMs} мс</span>{attempt.errorDetail && <small>{attempt.errorDetail}</small>}</div>)}{service.attempts.length === 0 && <span className="muted">Попыток ещё не было.</span>}</div></details>)}</div>
        </>}
      </section>
    </div>
  </AdminShell>
}

function StatusDot({ status }: { status: string }) { return <span className={`collection-status-dot collection-status-dot--${status.toLowerCase()}`} /> }

function CollectionStats({ collection }: { collection: OpenApiCollection }) {
  const values = [['Найдено', collection.counts.success], ['Обрабатывается', collection.counts.total - collection.counts.processed], ['Документация отсутствует', collection.counts.missing], ['Ошибка авторизации', collection.counts.authError], ['Недоступно', collection.counts.unavailable], ['Некорректно', collection.counts.invalid]] as const
  return <div className="openapi-collection-stats">{values.map(([label, value]) => <div key={label}><strong>{value}</strong><span>{label}</span></div>)}</div>
}

function statusLabel(status: OpenApiCollectionStatus) {
  return ({ QUEUED: 'В очереди', RUNNING: 'Сбор выполняется', COMPLETED: 'Завершён', COMPLETED_WITH_ERRORS: 'Завершён с ошибками', CANCEL_REQUESTED: 'Останавливается', CANCELLED: 'Остановлен', FAILED: 'Ошибка сбора' } as const)[status]
}

function serviceStatusLabel(status: string) {
  return ({ QUEUED: 'В очереди', RUNNING: 'Обрабатывается', SUCCESS: 'Документация получена', NOT_FOUND: 'Документация отсутствует', AUTH_ERROR: 'Ошибка авторизации', UNAVAILABLE: 'Сервис недоступен', INVALID_DOCUMENT: 'Ответ не является OpenAPI', CANCELLED: 'Отменено', FAILED: 'Ошибка' } as Record<string, string>)[status] ?? status
}
