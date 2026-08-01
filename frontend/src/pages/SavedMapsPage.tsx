import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { CircleAlert, Copy, GitFork, Network, Pencil, Search, Trash2 } from 'lucide-react'
import { useMemo, useState } from 'react'
import { Link, useParams } from 'react-router-dom'
import { AppShell } from '../components/AppShell'
import { SaveMapDialog } from '../components/SaveMapDialog'
import { api } from '../lib/api'
import type { SavedMap } from '../types/api'

export function SavedMapsPage() {
  const { catalogId = '' } = useParams()
  const queryClient = useQueryClient()
  const [search, setSearch] = useState('')
  const [error, setError] = useState('')
  const [editingMap, setEditingMap] = useState<SavedMap>()
  const query = useQuery({
    queryKey: ['saved-maps', catalogId],
    queryFn: () => api.savedMaps(catalogId),
  })
  const maps = useMemo(() => {
    const needle = search.trim().toLocaleLowerCase('ru')
    if (!needle) return query.data ?? []
    return (query.data ?? []).filter((map) => (
      map.name.toLocaleLowerCase('ru').includes(needle)
      || map.description?.toLocaleLowerCase('ru').includes(needle)
    ))
  }, [query.data, search])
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
              onCopy={() => copy.mutate(map)}
              onEdit={() => {
                edit.reset()
                setEditingMap(map)
              }}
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
    </AppShell>
  )
}

function SavedMapCard({ map, catalogId, pending, onCopy, onEdit, onDelete }: {
  map: SavedMap
  catalogId: string
  pending: boolean
  onCopy: () => void
  onEdit: () => void
  onDelete: () => void
}) {
  const date = new Intl.DateTimeFormat('ru-RU', { dateStyle: 'medium', timeStyle: 'short' }).format(new Date(map.updatedAt))
  return (
    <article className="saved-map-card">
      <div className="saved-map-preview" aria-hidden="true">
        <i /><i /><i /><i />
        <GitFork size={25} />
      </div>
      <div className="saved-map-card__body">
        <div>
          <h3 title={map.name}>{map.name}</h3>
          <p>{map.description || 'Без описания'}</p>
        </div>
        <dl>
          <div><dt>Сервисы</dt><dd>{map.nodeCount}</dd></div>
          <div><dt>Связи</dt><dd>{map.edgeCount}</dd></div>
          <div><dt>Обновлена</dt><dd>{date}</dd></div>
        </dl>
        <div className="saved-map-card__actions">
          <Link className="primary-button primary-button--compact" to={`/catalogs/${catalogId}/map?savedMap=${encodeURIComponent(map.id)}`}>Открыть</Link>
          <button className="icon-button" type="button" disabled={pending} onClick={onEdit} title="Переименовать"><Pencil size={17} /></button>
          <button className="icon-button" type="button" disabled={pending} onClick={onCopy} title="Создать копию"><Copy size={17} /></button>
          <button className="icon-button icon-button--danger" type="button" disabled={pending} onClick={onDelete} title="Удалить"><Trash2 size={17} /></button>
        </div>
      </div>
    </article>
  )
}
