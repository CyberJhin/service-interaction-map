import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { ArrowRight, CircleAlert, Copy, GitFork, History, LockKeyhole, Network, Pencil, Search, Share2, Trash2, UsersRound, X } from 'lucide-react'
import { useMemo, useState } from 'react'
import { Link, useParams } from 'react-router-dom'
import { AppShell } from '../components/AppShell'
import { SaveMapDialog } from '../components/SaveMapDialog'
import { SavedMapAccessDialog } from '../components/SavedMapAccessDialog'
import { SavedMapHistoryDialog } from '../components/SavedMapHistoryDialog'
import { useAuth } from '../auth/authState'
import { api } from '../lib/api'
import type { SavedMap } from '../types/api'

export function SavedMapsPage() {
  const { catalogId = '' } = useParams()
  const queryClient = useQueryClient()
  const { session } = useAuth()
  const [search, setSearch] = useState('')
  const [error, setError] = useState('')
  const [editingMap, setEditingMap] = useState<SavedMap>()
  const [migratingMap, setMigratingMap] = useState<SavedMap>()
  const [accessMap, setAccessMap] = useState<SavedMap>()
  const [historyMap, setHistoryMap] = useState<SavedMap>()
  const [scope, setScope] = useState<'ALL' | 'MINE' | 'SHARED'>('ALL')
  const revisions = useQuery({
    queryKey: ['catalog-revisions', catalogId],
    queryFn: () => api.revisions(catalogId),
  })
  const activeRevision = revisions.data?.find((revision) => revision.active)
  const query = useQuery({
    queryKey: ['saved-maps', catalogId],
    queryFn: () => api.savedMaps(catalogId),
  })
  const maps = useMemo(() => {
    const needle = search.trim().toLocaleLowerCase('ru')
    return (query.data ?? []).filter((map) => {
      const matchesScope = scope === 'ALL'
        || (scope === 'SHARED' && map.visibility === 'SHARED')
        || (scope === 'MINE' && map.currentUserRole === 'OWNER')
      const matchesSearch = !needle || map.name.toLocaleLowerCase('ru').includes(needle)
        || map.description?.toLocaleLowerCase('ru').includes(needle)
      return matchesScope && matchesSearch
    })
  }, [query.data, scope, search])
  const copy = useMutation({
    mutationFn: (map: SavedMap) => api.copySavedMap(catalogId, map.id, `${map.name} — копия`),
    onMutate: () => setError(''),
    onSuccess: () => {
      setError('')
      void queryClient.invalidateQueries({ queryKey: ['saved-maps', catalogId] })
    },
    onError: (value: Error) => setError(value.message),
  })
  const remove = useMutation({
    mutationFn: (map: SavedMap) => api.deleteSavedMap(catalogId, map.id),
    onMutate: () => setError(''),
    onSuccess: () => {
      setError('')
      void queryClient.invalidateQueries({ queryKey: ['saved-maps', catalogId] })
    },
    onError: (value: Error) => setError(value.message),
  })
  const edit = useMutation({
    mutationFn: ({ map, name, description }: { map: SavedMap; name: string; description: string }) => (
      api.updateSavedMap(catalogId, map.id, {
        name,
        description: description || null,
        state: map.state,
        version: map.version,
      })
    ),
    onMutate: () => setError(''),
    onSuccess: () => {
      setError('')
      setEditingMap(undefined)
      void queryClient.invalidateQueries({ queryKey: ['saved-maps', catalogId] })
    },
  })
  const migrationPreview = useQuery({
    queryKey: ['saved-map-migration-preview', catalogId, migratingMap?.id, activeRevision?.id],
    queryFn: () => api.previewSavedMapMigration(catalogId, migratingMap!.id, activeRevision!.id),
    enabled: Boolean(migratingMap && activeRevision),
  })
  const migrate = useMutation({
    mutationFn: (map: SavedMap) => api.migrateSavedMapCopy(catalogId, map.id, activeRevision?.id),
    onSuccess: () => {
      setMigratingMap(undefined)
      void queryClient.invalidateQueries({ queryKey: ['saved-maps', catalogId] })
    },
    onError: (value: Error) => setError(value.message),
  })

  return (
    <AppShell catalogId={catalogId} title="Сохранённые карты">
      <section className="content-card saved-maps-content">
        <div className="content-toolbar">
          <div>
            <h2>Рабочие карты</h2>
            <p className="muted">Открывайте подготовленные представления и продолжайте с того же места.</p>
          </div>
          <label className="input-with-icon search-control">
            <Search size={17} />
            <input value={search} onChange={(event) => setSearch(event.target.value)} placeholder="Поиск по названию и описанию" />
          </label>
        </div>
        <div className="saved-map-scope" aria-label="Фильтр карт">
          <button className={scope === 'ALL' ? 'is-active' : ''} onClick={() => setScope('ALL')}>Все</button>
          <button className={scope === 'MINE' ? 'is-active' : ''} onClick={() => setScope('MINE')}>Мои</button>
          <button className={scope === 'SHARED' ? 'is-active' : ''} onClick={() => setScope('SHARED')}>Общие</button>
        </div>
        {error && <div className="error-banner" role="alert">{error}</div>}
        {query.isPending && <div className="empty-state">Загружаем карты…</div>}
        {query.isError && (
          <div className="saved-maps-error" role="alert">
            <CircleAlert size={28} />
            <h2>Не удалось загрузить карты</h2>
            <p>{query.error.message}</p>
            <button className="secondary-button" type="button" onClick={() => void query.refetch()}>
              Повторить
            </button>
          </div>
        )}
        {!query.isError && (
          <div className="saved-map-grid">
            {maps.map((map) => <SavedMapCard
              key={map.id}
              map={map}
              catalogId={catalogId}
              pending={copy.isPending || remove.isPending}
              revisionNumber={revisions.data?.find((revision) => revision.id === map.catalogRevisionId)?.number}
              outdated={Boolean(activeRevision && map.catalogRevisionId !== activeRevision.id)}
              onMigrate={() => setMigratingMap(map)}
              onCopy={() => copy.mutate(map)}
              onEdit={() => {
                edit.reset()
                setEditingMap(map)
              }}
              onAccess={() => setAccessMap(map)}
              onHistory={() => setHistoryMap(map)}
              onDelete={() => {
                if (window.confirm(`Удалить карту «${map.name}»? Это действие нельзя отменить.`)) remove.mutate(map)
              }}
            />)}
          </div>
        )}
        {!query.isPending && !query.isError && maps.length === 0 && (
          <div className="saved-maps-empty">
            <span><Network size={28} /></span>
            <h2>{search ? 'Карты не найдены' : 'Пока нет сохранённых карт'}</h2>
            <p>{search ? 'Измените поисковый запрос.' : 'Настройте карту зависимостей и сохраните её для дальнейшей работы.'}</p>
            {!search && <Link className="primary-button" to={`/catalogs/${catalogId}/map`}>Открыть карту</Link>}
          </div>
        )}
      </section>
      <SaveMapDialog
        open={Boolean(editingMap)}
        title="Изменить карту"
        hint="Название и описание изменятся, состояние графа останется прежним."
        submitLabel="Сохранить изменения"
        initialName={editingMap?.name}
        initialDescription={editingMap?.description}
        pending={edit.isPending}
        error={edit.isError ? edit.error.message : undefined}
        onClose={() => {
          if (!edit.isPending) {
            edit.reset()
            setEditingMap(undefined)
          }
        }}
        onSubmit={(name, description) => {
          if (editingMap) edit.mutate({ map: editingMap, name, description })
        }}
      />
      {accessMap && <SavedMapAccessDialog
        map={accessMap}
        catalogId={catalogId}
        sharingEnabled={session?.user?.id !== 'local-development'}
        onClose={() => setAccessMap(undefined)}
        onMapUpdated={(updated) => setAccessMap(updated)}
      />}
      {historyMap && <SavedMapHistoryDialog
        map={historyMap}
        catalogId={catalogId}
        onClose={() => setHistoryMap(undefined)}
        onRestored={(updated) => setHistoryMap(updated)}
      />}
      {migratingMap && (
        <div className="modal-backdrop" role="presentation">
          <section className="action-dialog migration-dialog" role="dialog" aria-modal="true" aria-labelledby="migration-title">
            <button className="icon-button action-dialog__close" onClick={() => setMigratingMap(undefined)} aria-label="Закрыть"><X size={18} /></button>
            <p className="eyebrow">Перенос через копию</p>
            <h2 id="migration-title">Обновить «{migratingMap.name}»</h2>
            <p className="muted">Исходная карта останется на своей версии каталога. Будет создана независимая копия для текущей версии.</p>
            {migrationPreview.isPending && <div className="empty-state">Сопоставляем сервисы…</div>}
            {migrationPreview.isError && <div className="error-banner" role="alert">{migrationPreview.error.message}</div>}
            {migrationPreview.data && <div className="migration-report">
              <div><span>Версия каталога</span><strong>{revisionLabel(revisions.data, migrationPreview.data.sourceRevisionId)} <ArrowRight size={15} /> {revisionLabel(revisions.data, migrationPreview.data.targetRevisionId)}</strong></div>
              <div><span>Сервисы после переноса</span><strong>{migrationPreview.data.nodeCount ?? '—'}</strong></div>
              <div><span>Связи после переноса</span><strong>{migrationPreview.data.edgeCount ?? '—'}</strong></div>
              {(migrationPreview.data.removedExpandedServiceIds.length + migrationPreview.data.removedHiddenServiceIds.length > 0) &&
                <div className="migration-warning"><CircleAlert size={18} /><span>Исчезнувшие настройки будут исключены только из новой копии: {[...migrationPreview.data.removedExpandedServiceIds, ...migrationPreview.data.removedHiddenServiceIds].join(', ')}</span></div>}
              {!migrationPreview.data.canMigrate && <div className="error-banner">Ключевой сервис отсутствует: {migrationPreview.data.missingRootServiceIds.join(', ')}</div>}
            </div>}
            <div className="action-dialog__actions">
              <button className="secondary-button" onClick={() => setMigratingMap(undefined)}>Отмена</button>
              <button className="primary-button" disabled={!migrationPreview.data?.canMigrate || migrate.isPending} onClick={() => migrate.mutate(migratingMap)}>
                {migrate.isPending ? 'Создаём копию…' : 'Создать копию для новой версии'}
              </button>
            </div>
          </section>
        </div>
      )}
    </AppShell>
  )
}

function SavedMapCard({ map, catalogId, pending, revisionNumber, outdated, onMigrate, onCopy, onEdit, onAccess, onHistory, onDelete }: {
  map: SavedMap
  catalogId: string
  pending: boolean
  revisionNumber?: number
  outdated: boolean
  onMigrate: () => void
  onCopy: () => void
  onEdit: () => void
  onAccess: () => void
  onHistory: () => void
  onDelete: () => void
}) {
  const date = new Intl.DateTimeFormat('ru-RU', { dateStyle: 'medium', timeStyle: 'short' }).format(new Date(map.updatedAt))
  const canEdit = map.currentUserRole !== 'VIEWER'
  const canManage = map.currentUserRole === 'OWNER'
  return (
    <article className="saved-map-card">
      <div className="saved-map-preview" aria-hidden="true">
        <i /><i /><i /><i />
        <GitFork size={25} />
      </div>
      <div className="saved-map-card__body">
        <div>
          <div className="saved-map-badges"><span className={`saved-map-revision ${outdated ? 'is-outdated' : ''}`}><History size={14} /> Версия v{revisionNumber ?? '?' }{outdated ? ' · есть новая' : ''}</span>
            <span className={`saved-map-visibility saved-map-visibility--${map.visibility.toLowerCase()}`}>{map.visibility === 'SHARED' ? <UsersRound size={13} /> : <LockKeyhole size={13} />}{map.visibility === 'SHARED' ? 'Общая' : 'Личная'} · {mapRoleLabel(map.currentUserRole)}</span>
          </div>
          <h3 title={map.name}>{map.name}</h3>
          <p>{map.description || 'Без описания'}</p>
          <p className="saved-map-audit">Владелец: {map.ownerName ?? 'Локальная область'} · изменил: {map.updatedByName ?? map.ownerName ?? '—'}</p>
        </div>
        <dl>
          <div><dt>Сервисы</dt><dd>{map.nodeCount}</dd></div>
          <div><dt>Связи</dt><dd>{map.edgeCount}</dd></div>
          <div><dt>Обновлена</dt><dd>{date}</dd></div>
        </dl>
        <div className="saved-map-card__actions">
          <Link className="primary-button primary-button--compact" to={`/catalogs/${catalogId}/map?savedMap=${encodeURIComponent(map.id)}`}>Открыть</Link>
          {outdated && <button className="secondary-button secondary-button--compact" type="button" disabled={pending} onClick={onMigrate}>Перенести</button>}
          {canEdit && <button className="icon-button" type="button" disabled={pending} onClick={onEdit} title="Переименовать"><Pencil size={17} /></button>}
          <button className="icon-button" type="button" disabled={pending} onClick={onCopy} title="Создать копию"><Copy size={17} /></button>
          <button className="icon-button" type="button" disabled={pending} onClick={onHistory} title="История и аудит"><History size={17} /></button>
          {canManage && <button className="icon-button" type="button" disabled={pending} onClick={onAccess} title="Настроить доступ"><Share2 size={17} /></button>}
          {canManage && <button className="icon-button icon-button--danger" type="button" disabled={pending} onClick={onDelete} title="Удалить"><Trash2 size={17} /></button>}
        </div>
      </div>
    </article>
  )
}

function mapRoleLabel(role: SavedMap['currentUserRole']) {
  return role === 'OWNER' ? 'владелец' : role === 'EDITOR' ? 'редактор' : 'просмотр'
}

function revisionLabel(revisions: Awaited<ReturnType<typeof api.revisions>> | undefined, id: string) {
  return `v${revisions?.find((revision) => revision.id === id)?.number ?? '?'}`
}
