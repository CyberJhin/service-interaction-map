import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { AlertTriangle, ArrowRight, CheckCircle2, Download, ExternalLink, FileArchive, History, Search, UploadCloud } from 'lucide-react'
import { useEffect, useMemo, useRef, useState } from 'react'
import { Link, useParams } from 'react-router-dom'
import { AppShell } from '../components/AppShell'
import { api, ApiError } from '../lib/api'
import { buildIntegrationFocusUrl } from '../lib/integrationFocus'
import type { CatalogRevisionComparison, CoverageStatus, EndpointSnapshot, FieldChange, IntegrationChange, IntegrationChangeStatus, ManualCoverage, ParserCoverage, RelationProtocol } from '../types/api'

const protocolOptions: RelationProtocol[] = ['REST', 'KAFKA', 'RABBITMQ', 'MESSAGING', 'UNKNOWN']

export function RevisionsPage() {
  const { catalogId = '' } = useParams()
  const queryClient = useQueryClient()
  const inputRef = useRef<HTMLInputElement>(null)
  const [file, setFile] = useState<File | null>(null)
  const [fromId, setFromId] = useState('')
  const [toId, setToId] = useState('')
  const [statusFilter, setStatusFilter] = useState<'CHANGED' | IntegrationChangeStatus>('CHANGED')
  const [protocolFilter, setProtocolFilter] = useState<'ALL' | RelationProtocol>('ALL')
  const [search, setSearch] = useState('')
  const revisions = useQuery({ queryKey: ['catalog-revisions', catalogId], queryFn: () => api.revisions(catalogId) })
  const status = useQuery({ queryKey: ['catalog-status', catalogId], queryFn: () => api.status(catalogId) })
  const canEdit = Boolean(status.data && status.data.role !== 'VIEWER')
  const ordered = useMemo(() => revisions.data ?? [], [revisions.data])

  useEffect(() => {
    if (ordered.length < 2 || fromId || toId) return
    setToId(ordered.find((revision) => revision.active)?.id ?? ordered[0].id)
    setFromId(ordered.find((revision) => !revision.active)?.id ?? ordered[1].id)
  }, [fromId, ordered, toId])

  const comparison = useQuery({
    queryKey: ['catalog-revision-comparison', catalogId, fromId, toId],
    queryFn: () => api.compareRevisions(catalogId, fromId, toId),
    enabled: Boolean(fromId && toId && fromId !== toId),
  })
  const coverage = useQuery({
    queryKey: ['revision-coverage', catalogId, fromId, toId],
    queryFn: () => api.revisionCoverage(catalogId, fromId, toId),
    enabled: Boolean(fromId && toId && fromId !== toId),
  })
  const updateCoverage = useMutation({
    mutationFn: (body: { integrationIdentity: string; status: CoverageStatus; reference?: string; note?: string }) =>
      api.updateRevisionCoverage(catalogId, fromId, toId, body),
    onSuccess: () => void queryClient.invalidateQueries({ queryKey: ['revision-coverage', catalogId, fromId, toId] }),
  })
  const upload = useMutation({
    mutationFn: () => {
      if (!file) throw new Error('Выберите ZIP-архив')
      return api.importRevision(catalogId, file)
    },
    onSuccess: () => {
      setFile(null)
      setFromId('')
      setToId('')
      if (inputRef.current) inputRef.current.value = ''
      void queryClient.invalidateQueries({ queryKey: ['catalog-revisions', catalogId] })
      void queryClient.invalidateQueries({ queryKey: ['catalog-status', catalogId] })
      void queryClient.invalidateQueries({ queryKey: ['services', catalogId] })
    },
  })
  const filtered = useMemo(() => comparison.data?.integrationChanges.filter((change) => {
    if (statusFilter === 'CHANGED' && change.status === 'UNCHANGED') return false
    if (statusFilter !== 'CHANGED' && change.status !== statusFilter) return false
    if (protocolFilter !== 'ALL' && change.protocol !== protocolFilter) return false
    const snapshot = change.after ?? change.before
    const haystack = [snapshot?.sourceServiceId, snapshot?.targetServiceId, snapshot?.integrationKey, snapshot?.destination, change.stableIdentity]
      .filter(Boolean).join(' ').toLowerCase()
    return haystack.includes(search.trim().toLowerCase())
  }) ?? [], [comparison.data, protocolFilter, search, statusFilter])

  return (
    <AppShell catalogId={catalogId} title="Версии каталога">
      <section className="revision-layout">
        {canEdit && <div className="content-card revision-upload-card">
          <div><p className="eyebrow">Обновление каталога</p><h2>Загрузить новую версию</h2>
            <p className="muted">Исходный YAML очищается от секретов до сохранения. Текущая версия останется неизменной.</p></div>
          <input ref={inputRef} type="file" accept=".zip,application/zip" onChange={(event) => setFile(event.target.files?.[0] ?? null)} />
          {file && <div className="selected-revision-file"><FileArchive size={18} /><span>{file.name}</span></div>}
          {upload.error && <div className="error-banner" role="alert">{upload.error instanceof ApiError ? upload.error.message : upload.error.message}</div>}
          <button className="primary-button" disabled={!file || upload.isPending} onClick={() => upload.mutate()}>
            <UploadCloud size={18} /> {upload.isPending ? 'Проверяем и создаём версию…' : 'Создать версию'}
          </button>
        </div>}
        <RevisionHistory revisions={ordered} />
      </section>

      {ordered.length >= 2 && <section className="content-card change-review">
        <header className="change-review__header">
          <div><p className="eyebrow">Integration Change Review</p><h2>Сравнение интеграций</h2>
            <p className="muted">Точные значения before/after, источник определения и нерешённые неоднозначности.</p></div>
          <div className="change-review__selectors">
            <RevisionSelect label="Было" value={fromId} revisions={ordered} onChange={(next) => {
              if (next === toId) setToId(fromId)
              setFromId(next)
            }} />
            <ArrowRight size={18} />
            <RevisionSelect label="Стало" value={toId} revisions={ordered} onChange={(next) => {
              if (next === fromId) setFromId(toId)
              setToId(next)
            }} />
          </div>
        </header>
        {fromId === toId && <div className="error-banner">Выберите две разные версии.</div>}
        {comparison.isPending && fromId !== toId && <div className="empty-state">Строим детальное сравнение…</div>}
        {comparison.isError && <div className="error-banner">{comparison.error.message}</div>}
        {comparison.data && <ChangeReview comparison={comparison.data} filtered={filtered} statusFilter={statusFilter}
          protocolFilter={protocolFilter} search={search} onStatus={setStatusFilter} onProtocol={setProtocolFilter}
          onSearch={setSearch} catalogId={catalogId} coverage={coverage.data ?? []} canEdit={canEdit}
          coveragePending={updateCoverage.isPending} onCoverage={(body) => updateCoverage.mutateAsync(body)}
          revisions={ordered} />}
      </section>}
      {ordered.length < 2 && <section className="content-card revision-comparison"><div className="empty-state">Загрузите вторую версию каталога, чтобы открыть Change Review.</div></section>}
    </AppShell>
  )
}

function RevisionHistory({ revisions }: { revisions: Awaited<ReturnType<typeof api.revisions>> }) {
  return <div className="content-card revision-history-card"><div className="content-toolbar"><div><h2>История версий</h2><p className="muted">Неизменяемые снимки очищенных конфигураций.</p></div></div>
    <div className="revision-list">{revisions.map((revision) => <article className={`revision-card ${revision.active ? 'is-active' : ''}`} key={revision.id}>
      <div className="revision-card__number">v{revision.number}</div><div><h3>Версия {revision.number} {revision.active && <span className="revision-badge"><CheckCircle2 size={14} /> текущая</span>}</h3>
        <p>{new Intl.DateTimeFormat('ru-RU', { dateStyle: 'medium', timeStyle: 'short' }).format(new Date(revision.createdAt))}</p><small>SHA-256 · {revision.sourceHash.slice(0, 12)}</small></div>
      <dl><div><dt>Сервисы</dt><dd>{revision.summary.services}</dd></div><div><dt>Связи</dt><dd>{revision.summary.relations}</dd></div></dl>
    </article>)}</div>
  </div>
}

function RevisionSelect({ label, value, revisions, onChange }: { label: string; value: string; revisions: Awaited<ReturnType<typeof api.revisions>>; onChange: (id: string) => void }) {
  return <label><span>{label}</span><select value={value} onChange={(event) => onChange(event.target.value)}>
    {revisions.map((revision) => <option key={revision.id} value={revision.id}>v{revision.number}{revision.active ? ' · текущая' : ''}</option>)}
  </select></label>
}

function ChangeReview({ comparison, filtered, statusFilter, protocolFilter, search, onStatus, onProtocol, onSearch, catalogId, coverage, canEdit, coveragePending, onCoverage, revisions }: {
  comparison: CatalogRevisionComparison; filtered: IntegrationChange[]; statusFilter: 'CHANGED' | IntegrationChangeStatus;
  protocolFilter: 'ALL' | RelationProtocol; search: string; onStatus: (value: 'CHANGED' | IntegrationChangeStatus) => void;
  onProtocol: (value: 'ALL' | RelationProtocol) => void; onSearch: (value: string) => void; catalogId: string;
  coverage: ManualCoverage[]; canEdit: boolean; coveragePending: boolean;
  onCoverage: (body: { integrationIdentity: string; status: CoverageStatus; reference?: string; note?: string }) => Promise<ManualCoverage>;
  revisions: Awaited<ReturnType<typeof api.revisions>>
}) {
  const summary = comparison.integrationSummary
  return <>
    <div className="change-summary-grid">
      <SummaryCard label="Добавлено" value={summary.added} tone="added" /><SummaryCard label="Удалено" value={summary.removed} tone="removed" />
      <SummaryCard label="Изменено" value={summary.modified} tone="modified" /><SummaryCard label="Без изменений" value={summary.unchanged} tone="unchanged" />
      <SummaryCard label="Неоднозначно" value={summary.ambiguous} tone="ambiguous" />
    </div>
    <div className="change-review__tools">
      <label className="change-search"><Search size={16} /><input value={search} onChange={(event) => onSearch(event.target.value)} placeholder="Сервис, endpoint, destination…" /></label>
      <select value={statusFilter} onChange={(event) => onStatus(event.target.value as 'CHANGED' | IntegrationChangeStatus)}>
        <option value="CHANGED">Только изменения</option><option value="ADDED">Добавленные</option><option value="REMOVED">Удалённые</option><option value="MODIFIED">Изменённые</option><option value="UNCHANGED">Без изменений</option>
      </select>
      <select value={protocolFilter} onChange={(event) => onProtocol(event.target.value as 'ALL' | RelationProtocol)}><option value="ALL">Все протоколы</option>{protocolOptions.map((value) => <option key={value}>{value}</option>)}</select>
      <button className="secondary-button" onClick={() => void downloadReview(catalogId, comparison, 'json')}><Download size={15} /> JSON</button>
      <button className="secondary-button" onClick={() => void downloadReview(catalogId, comparison, 'markdown')}><Download size={15} /> Markdown</button>
      <button className="secondary-button" onClick={() => void downloadReview(catalogId, comparison, 'html')}><Download size={15} /> HTML</button>
    </div>
    <div className="change-review__body">
      <div className="integration-change-list">{filtered.length ? filtered.map((change) => <IntegrationChangeCard key={change.stableIdentity} change={change} catalogId={catalogId} revisionId={change.status === 'REMOVED' ? comparison.fromRevision.id : comparison.toRevision.id} coverage={coverage.find((item) => item.integrationIdentity === change.stableIdentity)} canEdit={canEdit} coveragePending={coveragePending} onCoverage={onCoverage} />) : <div className="empty-state">По выбранным фильтрам изменений нет.</div>}</div>
      <aside className="change-review__aside">
        {canEdit && <OpenApiSnapshotUpload catalogId={catalogId} revisions={revisions} defaultRevisionId={comparison.toRevision.id} />}
        <ContractDiffPanel diff={comparison.openApiDiff} />
        <Coverage title={`Покрытие парсера · v${comparison.fromRevision.number}`} coverage={comparison.fromParserCoverage} />
        <Coverage title={`Покрытие парсера · v${comparison.toRevision.number}`} coverage={comparison.toParserCoverage} />
        <section className="obligation-panel"><h3>Технические проверки · {comparison.technicalObligations.length}</h3>{comparison.technicalObligations.map((item) => <article key={item.id} className={`obligation obligation--${item.severity.toLowerCase()}`}><strong>{item.title}</strong><p>{item.rationale}</p><small>{item.status}</small></article>)}</section>
      </aside>
    </div>
  </>
}

function OpenApiSnapshotUpload({ catalogId, revisions, defaultRevisionId }: {
  catalogId: string;
  revisions: Awaited<ReturnType<typeof api.revisions>>;
  defaultRevisionId: string
}) {
  const queryClient = useQueryClient()
  const inputRef = useRef<HTMLInputElement>(null)
  const [revisionId, setRevisionId] = useState(defaultRevisionId)
  const [serviceId, setServiceId] = useState('')
  const [file, setFile] = useState<File | null>(null)
  const [success, setSuccess] = useState('')
  const revision = revisions.find((item) => item.id === revisionId)
  const services = useQuery({
    queryKey: ['services', catalogId, revisionId],
    queryFn: () => api.services(catalogId, undefined, revisionId),
    enabled: Boolean(revisionId),
  })
  useEffect(() => {
    setRevisionId((current) => revisions.some((item) => item.id === current)
      ? current
      : revisions.find((item) => item.id === defaultRevisionId)?.id ?? revisions[0]?.id ?? '')
  }, [defaultRevisionId, revisions])
  useEffect(() => {
    if (!services.data?.some((service) => service.id === serviceId)) setServiceId(services.data?.[0]?.id ?? '')
  }, [serviceId, services.data])
  const upload = useMutation({
    mutationFn: () => {
      if (!file || !serviceId) throw new Error('Выберите сервис и документ')
      return api.uploadRevisionOpenApiSnapshot(catalogId, revisionId, serviceId, file)
    },
    onSuccess: () => {
      setSuccess(`OpenAPI приложен к ${serviceId} · v${revision?.number ?? '?'}`)
      setFile(null)
      if (inputRef.current) inputRef.current.value = ''
      void queryClient.invalidateQueries({ queryKey: ['catalog-revision-comparison', catalogId] })
      void queryClient.invalidateQueries({ queryKey: ['openapi-collections', catalogId, revisionId] })
    },
  })
  const changeRevision = (next: string) => {
    setRevisionId(next)
    setServiceId('')
    setFile(null)
    setSuccess('')
    if (inputRef.current) inputRef.current.value = ''
  }
  return <section className="snapshot-upload"><h3>Offline OpenAPI</h3>
    <p>Здесь хранится контракт API конкретного сервиса в конкретной версии каталога. Он нужен, чтобы сравнивать endpoints и DTO между версиями. Направление «Было → Стало» менять не требуется.</p>
    <div className="snapshot-upload__note"><strong>Что приложить?</strong><span>Один JSON/YAML-документ OpenAPI или Swagger, опубликованный выбранным сервисом.</span></div>
    <label><span>1. Версия каталога</span><small>Выберите версию, которой соответствует документ.</small>
      <select aria-label="Версия каталога" value={revisionId} disabled={upload.isPending} onChange={(event) => changeRevision(event.target.value)}>
        {revisions.map((item) => <option key={item.id} value={item.id}>v{item.number}{item.active ? ' · текущая' : ''}</option>)}
      </select>
    </label>
    <label><span>2. Сервис-владелец API</span><small>Это сервис, который предоставляет описанные endpoints.</small>
      <select aria-label="Сервис-владелец API" value={serviceId} disabled={upload.isPending || services.isPending || !services.data?.length} onChange={(event) => { setServiceId(event.target.value); setSuccess('') }}>
        {services.isPending && <option value="">Загружаем сервисы…</option>}
        {!services.isPending && !services.data?.length && <option value="">В этой версии сервисы не найдены</option>}
        {services.data?.map((service) => <option key={service.id} value={service.id}>{service.displayName}</option>)}
      </select>
    </label>
    <label><span>3. Файл OpenAPI</span><small>Поддерживаются .json, .yaml и .yml.</small>
      <input ref={inputRef} aria-label="Файл OpenAPI" type="file" disabled={upload.isPending} accept=".json,.yaml,.yml,application/json,application/yaml" onChange={(event) => { setFile(event.target.files?.[0] ?? null); setSuccess('') }} />
    </label>
    {file && <div className="snapshot-upload__selection"><FileArchive size={15} /><span><strong>{file.name}</strong><small>Будет привязан к {serviceId || '—'} · v{revision?.number ?? '—'}</small></span></div>}
    {upload.error && <div className="error-banner">{upload.error.message}</div>}
    {success && <div className="snapshot-upload__success" role="status"><CheckCircle2 size={15} />{success}</div>}
    <button className="secondary-button" disabled={!file || !serviceId || !revisionId || upload.isPending} onClick={() => upload.mutate()}>{upload.isPending ? 'Проверяем документ…' : `Приложить к ${serviceId || 'сервису'} · v${revision?.number ?? '—'}`}</button>
  </section>
}

function ContractDiffPanel({ diff }: { diff: CatalogRevisionComparison['openApiDiff'] }) {
  if (!diff.available) return <section className="contract-diff-panel is-unavailable"><h3>OpenAPI contract diff</h3><p>{diff.message}</p><small>Удалённый сбор не запускается автоматически из review.</small></section>
  return <section className="contract-diff-panel"><h3>OpenAPI contract diff</h3><div className="contract-diff-summary"><strong>{diff.summary.breakingChanges}</strong><span>breaking</span><strong>{diff.summary.compatibleChanges}</strong><span>compatible</span><strong>{diff.summary.unknownChanges}</strong><span>unknown</span></div>
    <p>{diff.summary.servicesCompared} сервисов · snapshots {diff.fromCollectionId} → {diff.toCollectionId}</p>
    <div className="contract-service-list">{diff.services.filter((service) => service.changes.length).map((service) => <details key={service.serviceId}><summary>{service.serviceId} · {service.changes.length}</summary>{service.changes.map((change) => <article key={`${change.elementType}-${change.key}`} className={`compatibility compatibility--${change.compatibility.toLowerCase()}`}><strong>{change.compatibility} · {change.status} · {change.elementType}</strong><code>{change.key}</code>{change.classificationReason && <small>{change.classificationReason}</small>}{change.fieldChanges.map((field) => <div key={field.pointer}><span>{field.compatibility} · {field.pointer}</span><Value value={field.beforeValue} /><ArrowRight size={11} /><Value value={field.afterValue} />{field.classificationReason && <small>{field.classificationReason}</small>}</div>)}</article>)}</details>)}</div>
  </section>
}

function IntegrationChangeCard({ change, catalogId, revisionId, coverage, canEdit, coveragePending, onCoverage }: { change: IntegrationChange; catalogId: string; revisionId: string; coverage?: ManualCoverage; canEdit: boolean; coveragePending: boolean; onCoverage: (body: { integrationIdentity: string; status: CoverageStatus; reference?: string; note?: string }) => Promise<ManualCoverage> }) {
  const snapshot = change.after ?? change.before!
  const focusUrl = buildIntegrationFocusUrl(catalogId, revisionId, change)
  const semanticChanges = describeSemanticChanges(change)
  const reviewChecks = buildReviewChecks(change, semanticChanges)
  return <details className={`integration-change integration-change--${change.status.toLowerCase()}`} open={change.status === 'MODIFIED'}>
    <summary><span className="change-status">{statusLabel(change.status)}</span><strong>{snapshot.sourceServiceId} <ArrowRight size={14} /> {snapshot.targetServiceId}</strong><code>{change.protocol}</code><span>{semanticChanges.length ? changeCountLabel(semanticChanges.length) : ''}</span></summary>
    <div className="integration-change__content">
      {(snapshot.identityAmbiguous || snapshot.diagnostics.length > 0) && <div className="change-warning"><AlertTriangle size={16} />{snapshot.identityAmbiguous ? 'Идентичность неоднозначна; автоматическое объединение не скрывается.' : snapshot.diagnostics.map((item) => item.message).join(' · ')}</div>}
      {change.status === 'MODIFIED' && <SemanticChangeList changes={semanticChanges} />}
      {change.status !== 'MODIFIED' && <SnapshotFacts snapshot={snapshot} />}
      <ReviewChecklist checks={reviewChecks} />
      <TechnicalChangeDetails change={change} />
      <CoverageEditor catalogId={catalogId} identity={change.stableIdentity} value={coverage} canEdit={canEdit} pending={coveragePending} onSave={onCoverage} />
      <Link className="secondary-button" to={focusUrl}>Открыть фрагмент 2 уровня <ExternalLink size={14} /></Link>
    </div>
  </details>
}

type SemanticChange = {
  key: string
  status: 'ADDED' | 'REMOVED' | 'MODIFIED'
  title: string
  beforeValue: unknown
  afterValue: unknown
  field: string
}

const technicalFields = new Set(['evidence', 'diagnostics'])

function describeSemanticChanges(change: IntegrationChange): SemanticChange[] {
  return change.fieldChanges.flatMap((field) => {
    if (technicalFields.has(field.field)) return []
    if (field.field === 'endpointTemplates') return describeEndpointChanges(field)
    const status = field.beforeValue == null ? 'ADDED' : field.afterValue == null ? 'REMOVED' : 'MODIFIED'
    return [{
      key: field.field,
      status,
      title: fieldChangeTitle(field.field, status),
      beforeValue: field.beforeValue,
      afterValue: field.afterValue,
      field: field.field,
    }]
  })
}

function describeEndpointChanges(field: FieldChange): SemanticChange[] {
  const before = endpointSnapshots(field.beforeValue)
  const after = endpointSnapshots(field.afterValue)
  const beforeByName = new Map(before.map((endpoint) => [endpoint.propertyName, endpoint]))
  const afterByName = new Map(after.map((endpoint) => [endpoint.propertyName, endpoint]))
  const names = [...new Set([...before.map((endpoint) => endpoint.propertyName), ...after.map((endpoint) => endpoint.propertyName)])]
  return names.flatMap((name) => {
    const previous = beforeByName.get(name)
    const current = afterByName.get(name)
    if (previous && current && endpointDisplayValue(previous) === endpointDisplayValue(current)) return []
    const status = !previous ? 'ADDED' : !current ? 'REMOVED' : 'MODIFIED'
    return [{
      key: `endpointTemplates:${name}`,
      status,
      title: `${status === 'ADDED' ? 'Добавлен' : status === 'REMOVED' ? 'Удалён' : 'Изменён'} endpoint ${name}`,
      beforeValue: previous ? endpointDisplayValue(previous) : null,
      afterValue: current ? endpointDisplayValue(current) : null,
      field: 'endpointTemplates',
    }]
  })
}

function endpointSnapshots(value: unknown): EndpointSnapshot[] {
  if (!Array.isArray(value)) return []
  return value.filter((item): item is EndpointSnapshot => Boolean(item && typeof item === 'object' && 'propertyName' in item && typeof item.propertyName === 'string' && 'rawValue' in item && typeof item.rawValue === 'string'))
}

function endpointDisplayValue(endpoint: EndpointSnapshot) {
  return endpoint.resolvedValue?.trim() || endpoint.rawValue
}

function fieldChangeTitle(field: string, status: SemanticChange['status']) {
  const action = status === 'ADDED' ? 'Добавлено' : status === 'REMOVED' ? 'Удалено' : 'Изменено'
  if (field === 'baseUrlRaw') return `${action}: адрес сервиса`
  if (field === 'destination') return `${action}: очередь или топик`
  if (field === 'targetServiceId') return `${action}: целевой сервис`
  return `${action}: ${fieldLabel(field)}`
}

function SemanticChangeList({ changes }: { changes: SemanticChange[] }) {
  if (!changes.length) return <section className="semantic-change-list"><h3>Что изменилось</h3><p className="semantic-change-empty">Бизнес-параметры связи не изменились. Обновились только технические сведения об источнике определения.</p></section>
  return <section className="semantic-change-list"><h3>Что изменилось</h3><div>{changes.map((change) => <article className={`semantic-change semantic-change--${change.status.toLowerCase()}`} key={change.key}>
    <header><span>{semanticStatusLabel(change.status)}</span><strong>{change.title}</strong></header>
    <div className="semantic-change__values">
      {change.status !== 'ADDED' && <ChangeValue label="Было" value={change.beforeValue} />}
      {change.status === 'MODIFIED' && <ArrowRight aria-hidden="true" size={17} />}
      {change.status !== 'REMOVED' && <ChangeValue label="Стало" value={change.afterValue} />}
    </div>
  </article>)}</div></section>
}

function ChangeValue({ label, value }: { label: string; value: unknown }) {
  return <div className="semantic-change__value"><span>{label}</span><Value value={value} /></div>
}

function ReviewChecklist({ checks }: { checks: string[] }) {
  return <section className="change-checklist"><h3>Что проверить</h3><ul>{checks.map((check) => <li key={check}><CheckCircle2 aria-hidden="true" size={16} /><span>{check}</span></li>)}</ul></section>
}

function buildReviewChecks(change: IntegrationChange, semanticChanges: SemanticChange[]) {
  const checks: string[] = []
  if (change.status === 'ADDED') checks.push('Подтвердить, что новая связь ожидаема и разрешена архитектурой системы.')
  if (change.status === 'REMOVED') checks.push('Убедиться, что потребители больше не зависят от удалённой связи.')
  semanticChanges.forEach((item) => {
    if (item.field === 'baseUrlRaw') checks.push(`Проверить доступность нового адреса ${formatInlineValue(item.afterValue)} из окружения сервиса-источника.`)
    else if (item.field === 'endpointTemplates' && item.status === 'REMOVED') checks.push(`Подтвердить, что ${item.title.replace('Удалён endpoint ', '')} больше не используется клиентом.`)
    else if (item.field === 'endpointTemplates') checks.push(`Проверить наличие ${formatInlineValue(item.afterValue)} и совместимость request/response DTO.`)
    else if (item.field === 'destination') checks.push('Проверить маршрутизацию сообщений и наличие producer/consumer для новой очереди или топика.')
    else if (item.field === 'targetServiceId') checks.push('Подтвердить, что связь разрешилась на правильный целевой сервис.')
    else checks.push(`Оценить влияние изменения «${fieldLabel(item.field)}» на вызывающий и целевой сервисы.`)
  })
  return [...new Set(checks.length ? checks : ['Подтвердить корректность связи и отсутствие влияния на существующие сценарии.'])]
}

function formatInlineValue(value: unknown) {
  if (typeof value === 'string' || typeof value === 'number' || typeof value === 'boolean') return String(value)
  return 'нового значения'
}

function TechnicalChangeDetails({ change }: { change: IntegrationChange }) {
  const beforeEvidence = change.before?.evidence ?? []
  const afterEvidence = change.after?.evidence ?? []
  const diagnostics = change.after?.diagnostics ?? change.before?.diagnostics ?? []
  const technicalChanges = change.fieldChanges.filter((field) => technicalFields.has(field.field))
  return <details className="change-technical-details"><summary>Технические детали и источник</summary><div>
    {technicalChanges.length > 0 && <p>Вместе с бизнес-параметрами обновились сведения об источнике или диагностике парсера.</p>}
    {beforeEvidence.length > 0 && change.status === 'MODIFIED' && <EvidenceList title="Источник до изменения" evidence={beforeEvidence} />}
    {afterEvidence.length > 0 && <EvidenceList title={change.status === 'MODIFIED' ? 'Источник после изменения' : 'Источник определения'} evidence={afterEvidence} />}
    {change.status === 'REMOVED' && beforeEvidence.length > 0 && <EvidenceList title="Источник определения" evidence={beforeEvidence} />}
    {diagnostics.length > 0 && <section className="technical-diagnostics"><strong>Диагностика парсера</strong>{diagnostics.map((item, index) => <p key={`${item.code}-${index}`}>{item.code} · {item.message}</p>)}</section>}
  </div></details>
}

function EvidenceList({ title, evidence }: { title: string; evidence: NonNullable<IntegrationChange['after']>['evidence'] }) {
  return <section className="change-evidence"><strong>{title}</strong>{evidence.map((source, index) => <code key={`${source.relativeFilePath}-${source.yamlPath}-${index}`}>{source.relativeFilePath} · {source.yamlPath}{source.extractor ? ` · ${source.extractor}` : ''}</code>)}</section>
}

function CoverageEditor({ catalogId, identity, value, canEdit, pending, onSave }: { catalogId: string; identity: string; value?: ManualCoverage; canEdit: boolean; pending: boolean; onSave: (body: { integrationIdentity: string; status: CoverageStatus; reference?: string; note?: string }) => Promise<ManualCoverage> }) {
  const [status, setStatus] = useState<CoverageStatus>(value?.status ?? 'UNASSESSED')
  const [reference, setReference] = useState(value?.reference ?? '')
  const [note, setNote] = useState(value?.note ?? '')
  const [showHistory, setShowHistory] = useState(false)
  const history = useQuery({ queryKey: ['revision-coverage-history', catalogId, value?.id], queryFn: () => api.revisionCoverageHistory(catalogId, value!.id), enabled: showHistory && Boolean(value) })
  useEffect(() => { setStatus(value?.status ?? 'UNASSESSED'); setReference(value?.reference ?? ''); setNote(value?.note ?? '') }, [value])
  return <section className="coverage-editor"><header><div><strong>Результат проверки</strong><span>Зафиксируйте, как подтверждено изменение.</span></div>{value && <small>{value.assessedByName} · {new Intl.DateTimeFormat('ru-RU', { dateStyle: 'short', timeStyle: 'short' }).format(new Date(value.assessedAt))} · v{value.version}</small>}</header>
    <div className="coverage-editor__fields">
      <label><span>Статус</span><select aria-label="Статус проверки" value={status} disabled={!canEdit} onChange={(event) => setStatus(event.target.value as CoverageStatus)}><option value="UNASSESSED">Ещё не проверено</option><option value="MANUAL">Подтверждено вручную</option><option value="AUTOMATED">Подтверждено автотестом</option><option value="NOT_APPLICABLE">Проверка не требуется</option></select></label>
      <label><span>Подтверждение</span><input value={reference} disabled={!canEdit} onChange={(event) => setReference(event.target.value)} placeholder="Ссылка на задачу, тест или CI" /></label>
      <label className="coverage-editor__note"><span>Комментарий</span><input value={note} disabled={!canEdit} onChange={(event) => setNote(event.target.value)} placeholder="Что проверено и какой результат" /></label>
    </div>
    <div className="coverage-editor__actions">{canEdit && <button className="secondary-button" disabled={pending} onClick={() => void onSave({ integrationIdentity: identity, status, reference, note })}>Сохранить результат</button>}
    {value && <button className="secondary-button" onClick={() => setShowHistory((visible) => !visible)}><History size={14} /> История проверки</button>}</div>
    {showHistory && <div className="coverage-history">{history.isPending ? <small>Загружаем историю…</small> : history.data?.map((entry) => <article key={entry.current.version}><strong>v{entry.current.version} · {entry.current.assessedByName}</strong><time>{new Intl.DateTimeFormat('ru-RU', { dateStyle: 'short', timeStyle: 'short' }).format(new Date(entry.current.assessedAt))}</time><dl><div><dt>Status</dt><dd>{entry.previous?.status ?? '—'} → {entry.current.status}</dd></div><div><dt>Reference</dt><dd>{entry.previous?.reference ?? '—'} → {entry.current.reference ?? '—'}</dd></div><div><dt>Note</dt><dd>{entry.previous?.note ?? '—'} → {entry.current.note ?? '—'}</dd></div></dl></article>)}</div>}
  </section>
}

function SnapshotFacts({ snapshot }: { snapshot: NonNullable<IntegrationChange['after']> }) {
  const values = [['Integration key', snapshot.integrationKey], ['Base URL', snapshot.baseUrlRaw], ['Destination', snapshot.destination], ['Producer binding', snapshot.producerBinding], ['Consumer binding', snapshot.consumerBinding], ['Consumer group', snapshot.consumerGroup], ['Уверенность', snapshot.confidence]]
  return <dl className="snapshot-facts">{values.filter(([, value]) => value != null).map(([label, value]) => <div key={label}><dt>{label}</dt><dd>{value}</dd></div>)}</dl>
}

function Value({ value }: { value: unknown }) {
  if (value == null) return <span className="empty-value">—</span>
  if (typeof value === 'string' || typeof value === 'number' || typeof value === 'boolean') return <code>{String(value)}</code>
  return <pre>{JSON.stringify(value, null, 2)}</pre>
}

function Coverage({ title, coverage }: { title: string; coverage: ParserCoverage }) {
  return <section className="coverage-panel"><h3>{title}</h3><dl>
    <div><dt>Конфиги</dt><dd>{coverage.configFiles}</dd></div><div><dt>Сервисы</dt><dd>{coverage.recognizedServices}</dd></div>
    <div><dt>REST</dt><dd>{coverage.recognizedRestIntegrations}</dd></div><div><dt>Bindings</dt><dd>{coverage.recognizedMessageBindings}</dd></div>
    <div><dt>Игнорировано</dt><dd>{coverage.ignoredConfigFiles}</dd></div><div><dt>Malformed</dt><dd>{coverage.malformedYamlFiles}</dd></div>
    <div><dt>Unresolved</dt><dd>{coverage.unresolvedItems}</dd></div><div><dt>Ambiguous</dt><dd>{coverage.ambiguousItems}</dd></div>
  </dl><details className="parser-file-coverage"><summary>Файлы конфигурации · {coverage.files.length}</summary><div>{coverage.files.map((file, index) => <article id={`parser-file-${index}`} key={file.relativePath} className={`parser-file parser-file--${file.status.toLowerCase()}`}><header><code>{file.relativePath}</code><span>{file.status}</span></header><p>{file.reason}</p><dl><div><dt>Сервис</dt><dd>{file.serviceId ?? '—'}</dd></div><div><dt>Выбран</dt><dd>{file.selectedForService ? 'да' : 'нет'}</dd></div><div><dt>REST</dt><dd>{file.restIntegrations}</dd></div><div><dt>Bindings</dt><dd>{file.messageBindings}</dd></div></dl>{file.diagnostics.map((diagnostic, diagnosticIndex) => <div className="parser-file__diagnostic" id={`parser-file-${index}-diagnostic-${diagnosticIndex}`} key={`${diagnostic.code}-${diagnosticIndex}`}><strong>{diagnostic.code} · {diagnostic.severity}</strong><span>{diagnostic.message}</span>{diagnostic.source && <a href={`#parser-file-${index}`}>{diagnostic.source.relativeFilePath} · {diagnostic.source.yamlPath || 'root'}</a>}</div>)}</article>)}</div></details></section>
}

function SummaryCard({ label, value, tone }: { label: string; value: number; tone: string }) { return <article className={`change-summary change-summary--${tone}`}><strong>{value}</strong><span>{label}</span></article> }
function statusLabel(status: IntegrationChangeStatus) { return ({ ADDED: 'Добавлено', REMOVED: 'Удалено', MODIFIED: 'Изменено', UNCHANGED: 'Без изменений' })[status] }
function semanticStatusLabel(status: SemanticChange['status']) { return ({ ADDED: 'Добавлено', REMOVED: 'Удалено', MODIFIED: 'Изменено' })[status] }
function changeCountLabel(count: number) { const suffix = count % 10 === 1 && count % 100 !== 11 ? 'изменение' : count % 10 >= 2 && count % 10 <= 4 && (count % 100 < 12 || count % 100 > 14) ? 'изменения' : 'изменений'; return `${count} ${suffix}` }
function fieldLabel(field: string) { return ({ baseUrlRaw: 'Base URL', endpointTemplates: 'Endpoint templates', destination: 'Destination / topic / queue', producerGroup: 'Producer group', consumerGroup: 'Consumer group', producerBinder: 'Producer binder', consumerBinder: 'Consumer binder', targetServiceId: 'Целевой сервис', confidence: 'Уверенность', resolutionStrategy: 'Стратегия разрешения', evidence: 'Источник', diagnostics: 'Диагностика', protocol: 'Протокол' } as Record<string, string>)[field] ?? field }

async function downloadReview(catalogId: string, comparison: CatalogRevisionComparison, format: 'json' | 'markdown' | 'html') {
  const report = await api.downloadRevisionReview(catalogId, comparison.fromRevision.id, comparison.toRevision.id, format)
  const link = document.createElement('a'); link.href = URL.createObjectURL(report.blob); link.download = report.fileName; link.click(); URL.revokeObjectURL(link.href)
}
