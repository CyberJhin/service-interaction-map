import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { ArrowRight, CheckCircle2, FileArchive, GitCompareArrows, UploadCloud } from 'lucide-react'
import { useMemo, useRef, useState } from 'react'
import { useParams } from 'react-router-dom'
import { AppShell } from '../components/AppShell'
import { api, ApiError } from '../lib/api'

export function RevisionsPage() {
  const { catalogId = '' } = useParams()
  const queryClient = useQueryClient()
  const inputRef = useRef<HTMLInputElement>(null)
  const [file, setFile] = useState<File | null>(null)
  const revisions = useQuery({
    queryKey: ['catalog-revisions', catalogId],
    queryFn: () => api.revisions(catalogId),
  })
  const status = useQuery({
    queryKey: ['catalog-status', catalogId],
    queryFn: () => api.status(catalogId),
  })
  const canEdit = Boolean(status.data && status.data.role !== 'VIEWER')
  const ordered = revisions.data ?? []
  const active = ordered.find((revision) => revision.active)
  const previous = ordered.find((revision) => !revision.active)
  const comparison = useQuery({
    queryKey: ['catalog-revision-comparison', catalogId, previous?.id, active?.id],
    queryFn: () => api.compareRevisions(catalogId, previous!.id, active!.id),
    enabled: Boolean(previous && active),
  })
  const upload = useMutation({
    mutationFn: () => {
      if (!file) throw new Error('Выберите ZIP-архив')
      return api.importRevision(catalogId, file)
    },
    onSuccess: () => {
      setFile(null)
      if (inputRef.current) inputRef.current.value = ''
      void queryClient.invalidateQueries({ queryKey: ['catalog-revisions', catalogId] })
      void queryClient.invalidateQueries({ queryKey: ['catalog-status', catalogId] })
      void queryClient.invalidateQueries({ queryKey: ['services', catalogId] })
    },
  })
  const totals = useMemo(() => {
    const data = comparison.data
    return data ? {
      services: data.services.added.length + data.services.removed.length + data.services.changed.length,
      relations: data.relations.added.length + data.relations.removed.length + data.relations.changed.length,
    } : null
  }, [comparison.data])

  return (
    <AppShell catalogId={catalogId} title="Версии каталога">
      <section className="revision-layout">
        {canEdit && <div className="content-card revision-upload-card">
          <div>
            <p className="eyebrow">Обновление каталога</p>
            <h2>Загрузить новую версию</h2>
            <p className="muted">Текущая версия останется доступной. Новая станет активной только после успешной проверки ZIP.</p>
          </div>
          <input ref={inputRef} type="file" accept=".zip,application/zip" onChange={(event) => setFile(event.target.files?.[0] ?? null)} />
          {file && <div className="selected-revision-file"><FileArchive size={18} /><span>{file.name}</span></div>}
          {upload.error && <div className="error-banner" role="alert">{upload.error instanceof ApiError ? upload.error.message : upload.error.message}</div>}
          <button className="primary-button" disabled={!file || upload.isPending} onClick={() => upload.mutate()}>
            <UploadCloud size={18} /> {upload.isPending ? 'Проверяем и создаём версию…' : 'Создать версию'}
          </button>
        </div>}

        <div className="content-card revision-history-card">
          <div className="content-toolbar"><div><h2>История версий</h2><p className="muted">Каждая версия — неизменяемый снимок загруженных конфигураций.</p></div></div>
          {revisions.isPending && <div className="empty-state">Загружаем версии…</div>}
          {revisions.isError && <div className="error-banner" role="alert">{revisions.error.message}</div>}
          <div className="revision-list">
            {ordered.map((revision) => (
              <article className={`revision-card ${revision.active ? 'is-active' : ''}`} key={revision.id}>
                <div className="revision-card__number">v{revision.number}</div>
                <div><h3>Версия {revision.number} {revision.active && <span className="revision-badge"><CheckCircle2 size={14} /> текущая</span>}</h3>
                  <p>{new Intl.DateTimeFormat('ru-RU', { dateStyle: 'medium', timeStyle: 'short' }).format(new Date(revision.createdAt))}</p>
                  <small>SHA-256 · {revision.sourceHash.slice(0, 12)}</small>
                </div>
                <dl><div><dt>Сервисы</dt><dd>{revision.summary.services}</dd></div><div><dt>Связи</dt><dd>{revision.summary.relations}</dd></div></dl>
              </article>
            ))}
          </div>
        </div>
      </section>

      {comparison.data && (
        <section className="content-card revision-comparison">
          <div className="content-toolbar"><div><p className="eyebrow">Последнее обновление</p><h2>v{comparison.data.fromRevision.number} <ArrowRight size={18} /> v{comparison.data.toRevision.number}</h2></div>
            <span className="comparison-summary"><GitCompareArrows size={18} /> {totals?.services} сервисов · {totals?.relations} связей</span></div>
          <div className="comparison-columns">
            <ChangeColumn title="Сервисы" changes={comparison.data.services} />
            <ChangeColumn title="Связи" changes={comparison.data.relations} />
          </div>
        </section>
      )}
    </AppShell>
  )
}

function ChangeColumn({ title, changes }: { title: string; changes: { added: string[]; removed: string[]; changed: string[] } }) {
  return <div className="change-column"><h3>{title}</h3>
    <ChangeGroup label="Добавлено" values={changes.added} tone="added" />
    <ChangeGroup label="Удалено" values={changes.removed} tone="removed" />
    <ChangeGroup label="Изменено" values={changes.changed} tone="changed" />
  </div>
}

function ChangeGroup({ label, values, tone }: { label: string; values: string[]; tone: string }) {
  return <div className={`change-group change-group--${tone}`}><strong>{label} · {values.length}</strong>
    {values.length ? <ul>{values.slice(0, 8).map((value) => <li key={value}>{value}</li>)}</ul> : <span>Нет изменений</span>}
    {values.length > 8 && <small>И ещё {values.length - 8}</small>}
  </div>
}
