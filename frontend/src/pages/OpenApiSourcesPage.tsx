import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { ArrowDown, ArrowUp, CheckCircle2, CircleAlert, Play, Plus, Save, Trash2 } from 'lucide-react'
import { useEffect, useMemo, useState } from 'react'
import { Navigate } from 'react-router-dom'
import { AdminShell } from '../components/AdminShell'
import { useAuth } from '../auth/authState'
import { api } from '../lib/api'
import type { OpenApiProfile, OpenApiProfileDraft, OpenApiProbe, OpenApiRoutingGroup, OpenApiSource } from '../types/api'

function toDraft(profile: OpenApiProfile): OpenApiProfileDraft {
  return structuredClone({
    displayName: profile.displayName,
    active: profile.active,
    prefixMatch: profile.prefixMatch,
    maxParallelRequests: profile.maxParallelRequests,
    connectTimeoutMs: profile.connectTimeoutMs,
    readTimeoutMs: profile.readTimeoutMs,
    maxDocumentBytes: profile.maxDocumentBytes,
    maxRetries: profile.maxRetries,
    allowedHosts: profile.allowedHosts,
    sources: profile.sources,
    routing: profile.routing,
  })
}

export function OpenApiSourcesPage() {
  const { session } = useAuth()
  const queryClient = useQueryClient()
  const profile = useQuery({ queryKey: ['openapi-profile'], queryFn: api.openApiProfile, enabled: session?.user?.role === 'ADMIN' })
  const [draft, setDraft] = useState<OpenApiProfileDraft | null>(null)
  const [testService, setTestService] = useState('order-service')
  const [preview, setPreview] = useState<Awaited<ReturnType<typeof api.previewOpenApiProfile>> | null>(null)
  const [previewError, setPreviewError] = useState<string | null>(null)
  const [probeResult, setProbeResult] = useState<OpenApiProbe | null>(null)

  useEffect(() => { if (profile.data && !draft) setDraft(toDraft(profile.data)) }, [profile.data, draft])
  useEffect(() => {
    if (!draft || !testService.trim()) { setPreview(null); return }
    let active = true
    const timer = window.setTimeout(() => {
      api.previewOpenApiProfile(testService.trim(), draft).then((value) => {
        if (active) { setPreview(value); setPreviewError(null) }
      }).catch((error: Error) => {
        if (active) { setPreview(null); setPreviewError(error.message) }
      })
    }, 350)
    return () => { active = false; window.clearTimeout(timer) }
  }, [draft, testService])

  const save = useMutation({
    mutationFn: () => api.updateOpenApiProfile(profile.data!.version, draft!),
    onSuccess: (value) => {
      queryClient.setQueryData(['openapi-profile'], value)
      setDraft(toDraft(value))
    },
  })
  const probe = useMutation({
    mutationFn: () => api.probeOpenApiProfile(testService.trim(), draft!),
    onSuccess: setProbeResult,
  })
  const dirty = useMemo(() => Boolean(profile.data && draft && JSON.stringify(toDraft(profile.data)) !== JSON.stringify(draft)), [profile.data, draft])
  if (session?.user?.role !== 'ADMIN') return <Navigate to="/" replace />

  return <AdminShell title="Источники OpenAPI" description="Глобальный DEV-профиль, маршрутизация запросов и безопасная проверка шаблонов." actions={<button className="primary-button" disabled={!dirty || save.isPending || !draft} onClick={() => save.mutate()}><Save size={17} />{save.isPending ? 'Сохраняем…' : 'Сохранить правила'}</button>}>
    {profile.isPending && <section className="content-card"><div className="empty-state">Загружаем профиль…</div></section>}
    {(profile.error || save.error) && <div className="error-banner" role="alert">{(profile.error ?? save.error)?.message}</div>}
    {draft && <div className="openapi-admin-grid">
      <section className="content-card openapi-profile-card">
        <header className="openapi-card-heading"><div><p className="eyebrow">Профиль окружения</p><h2>{draft.displayName}</h2></div><label className="compact-toggle"><input type="checkbox" checked={draft.active} onChange={(event) => setDraft({ ...draft, active: event.target.checked })} /><span>{draft.active ? 'Активен' : 'Отключён'}</span></label></header>
        <div className="openapi-settings-grid">
          <label>Название профиля<input value={draft.displayName} maxLength={100} onChange={(event) => setDraft({ ...draft, displayName: event.target.value })} /></label>
          <label>Префикс особого маршрута<input value={draft.prefixMatch} maxLength={100} onChange={(event) => setDraft({ ...draft, prefixMatch: event.target.value })} /></label>
          <label>Параллельных запросов<input type="number" min={1} max={32} value={draft.maxParallelRequests} onChange={(event) => setDraft({ ...draft, maxParallelRequests: Number(event.target.value) })} /></label>
          <label>Connect timeout, мс<input type="number" min={100} max={60000} value={draft.connectTimeoutMs} onChange={(event) => setDraft({ ...draft, connectTimeoutMs: Number(event.target.value) })} /></label>
          <label>Read timeout, мс<input type="number" min={100} max={120000} value={draft.readTimeoutMs} onChange={(event) => setDraft({ ...draft, readTimeoutMs: Number(event.target.value) })} /></label>
          <label>Повторов при ошибке<input type="number" min={0} max={5} value={draft.maxRetries} onChange={(event) => setDraft({ ...draft, maxRetries: Number(event.target.value) })} /></label>
          <label className="openapi-wide-field">Разрешённые host/domain<textarea rows={3} value={draft.allowedHosts.join('\n')} onChange={(event) => setDraft({ ...draft, allowedHosts: event.target.value.split('\n').map((item) => item.trim()).filter(Boolean) })} /><small>Один host на строку. Wildcard разрешён только в виде *.dev.company.local.</small></label>
        </div>
      </section>

      <section className="content-card openapi-sources-card">
        <header className="openapi-card-heading"><div><p className="eyebrow">URL-шаблоны · {draft.sources.length}</p><h2>Источники</h2><small>Список не ограничен двумя типовыми URL: добавляйте дополнительные варианты по необходимости. Новый вариант автоматически включается в обе fallback-цепочки.</small></div><button className="secondary-button secondary-button--compact" onClick={() => setDraft(addSource(draft))}><Plus size={15} />Добавить URL-вариант</button></header>
        <div className="openapi-source-list">{draft.sources.map((source) => <article className="openapi-source-row" key={source.id}>
          <div className="openapi-source-row__head"><label className="compact-toggle"><input type="checkbox" checked={source.enabled} onChange={(event) => setDraft(updateSource(draft, source.id, { enabled: event.target.checked }))} /><span>{source.enabled ? 'Включён' : 'Отключён'}</span></label><button className="icon-button" title="Удалить источник" disabled={draft.sources.length === 1} onClick={() => setDraft(removeSource(draft, source.id))}><Trash2 size={16} /></button></div>
          <div className="openapi-source-fields"><label>Название<input value={source.displayName} onChange={(event) => setDraft(updateSource(draft, source.id, { displayName: event.target.value }))} /></label><label>Тип<select value={source.kind} onChange={(event) => setDraft(updateSource(draft, source.id, { kind: event.target.value as OpenApiSource['kind'] }))}><option value="COMMON_GATEWAY">Общий gateway</option><option value="INDIVIDUAL_HOST">Индивидуальный host</option><option value="CUSTOM">Дополнительный URL</option></select></label><label className="openapi-wide-field">URL-шаблон<input value={source.urlTemplate} onChange={(event) => setDraft(updateSource(draft, source.id, { urlTemplate: event.target.value }))} /><small>Обязательный маркер: {'{serviceId}'}. Можно создать несколько дополнительных вариантов.</small></label></div>
        </article>)}</div>
      </section>

      <section className="content-card openapi-routing-card">
        <header className="openapi-card-heading"><div><p className="eyebrow">Fallback</p><h2>Порядок источников</h2></div></header>
        <div className="openapi-routing-columns">
          <RoutingColumn title={`Имя начинается с ${draft.prefixMatch || '…'}`} group="PREFIX" draft={draft} onChange={setDraft} />
          <RoutingColumn title="По умолчанию" group="DEFAULT" draft={draft} onChange={setDraft} />
        </div>
      </section>

      <section className="content-card openapi-test-card">
        <header className="openapi-card-heading"><div><p className="eyebrow">Черновик не сохраняется</p><h2>Проверка шаблонов</h2></div><button className="primary-button" disabled={!testService.trim() || probe.isPending || Boolean(previewError)} onClick={() => probe.mutate()}><Play size={16} />{probe.isPending ? 'Проверяем…' : 'Проверить'}</button></header>
        <label>Тестовый сервис<input value={testService} onChange={(event) => { setTestService(event.target.value); setProbeResult(null) }} /></label>
        {previewError && <div className="error-banner">{previewError}</div>}
        <div className="openapi-preview-list">{preview?.urls.map((item) => <div key={item.sourceId}><span>{item.order}</span><div><strong>{item.sourceName}</strong><code>{item.url}</code></div></div>)}</div>
        {probe.error && <div className="error-banner">{probe.error.message}</div>}
        {probeResult && <div className="openapi-probe-list">{probeResult.results.map((result) => <article key={result.sourceId} className={`openapi-probe-result openapi-probe-result--${result.status === 'SUCCESS' ? 'success' : 'error'}`}>
          {result.status === 'SUCCESS' ? <CheckCircle2 size={19} /> : <CircleAlert size={19} />}<div><strong>{result.sourceName}</strong><span>{probeSummary(result)}</span><small>{result.durationMs} мс · {result.url}</small></div>
        </article>)}</div>}
      </section>
    </div>}
  </AdminShell>
}

function RoutingColumn({ title, group, draft, onChange }: { title: string; group: OpenApiRoutingGroup; draft: OpenApiProfileDraft; onChange: (value: OpenApiProfileDraft) => void }) {
  const sources = new Map(draft.sources.map((source) => [source.id, source]))
  const rules = draft.routing.filter((rule) => rule.group === group).sort((a, b) => a.priority - b.priority)
  return <div className="openapi-routing-column"><h3>{title}</h3>{rules.map((rule, index) => <div key={rule.sourceId}><span>{index + 1}</span><div><strong>{sources.get(rule.sourceId)?.displayName ?? rule.sourceId}</strong><small>{sources.get(rule.sourceId)?.enabled ? 'Используется' : 'Источник отключён'}</small></div><button className="icon-button" disabled={index === 0} onClick={() => onChange(moveRule(draft, group, rule.sourceId, -1))}><ArrowUp size={15} /></button><button className="icon-button" disabled={index === rules.length - 1} onClick={() => onChange(moveRule(draft, group, rule.sourceId, 1))}><ArrowDown size={15} /></button></div>)}</div>
}

function updateSource(draft: OpenApiProfileDraft, id: string, patch: Partial<OpenApiSource>) {
  return { ...draft, sources: draft.sources.map((source) => source.id === id ? { ...source, ...patch } : source) }
}

function addSource(draft: OpenApiProfileDraft): OpenApiProfileDraft {
  const id = `source-${Date.now().toString(36)}`
  const source: OpenApiSource = { id, displayName: `Дополнительный URL ${draft.sources.length + 1}`, kind: 'CUSTOM', urlTemplate: 'https://api.dev.company.local/{serviceId}/v3/api-docs', enabled: true }
  return { ...draft, sources: [...draft.sources, source], routing: [...draft.routing, { group: 'PREFIX', sourceId: id, priority: nextPriority(draft, 'PREFIX') }, { group: 'DEFAULT', sourceId: id, priority: nextPriority(draft, 'DEFAULT') }] }
}

function removeSource(draft: OpenApiProfileDraft, id: string): OpenApiProfileDraft {
  return { ...draft, sources: draft.sources.filter((source) => source.id !== id), routing: normalizeRouting(draft.routing.filter((rule) => rule.sourceId !== id)) }
}

function moveRule(draft: OpenApiProfileDraft, group: OpenApiRoutingGroup, sourceId: string, delta: number): OpenApiProfileDraft {
  const target = draft.routing.filter((rule) => rule.group === group).sort((a, b) => a.priority - b.priority)
  const index = target.findIndex((rule) => rule.sourceId === sourceId)
  const next = index + delta
  if (index < 0 || next < 0 || next >= target.length) return draft
  ;[target[index], target[next]] = [target[next], target[index]]
  const other = draft.routing.filter((rule) => rule.group !== group)
  return { ...draft, routing: [...other, ...target.map((rule, ruleIndex) => ({ ...rule, priority: ruleIndex + 1 }))] }
}

function normalizeRouting(routing: OpenApiProfileDraft['routing']) {
  return (['PREFIX', 'DEFAULT'] as const).flatMap((group) => routing.filter((rule) => rule.group === group).sort((a, b) => a.priority - b.priority).map((rule, index) => ({ ...rule, priority: index + 1 })))
}

function nextPriority(draft: OpenApiProfileDraft, group: OpenApiRoutingGroup) {
  return Math.max(0, ...draft.routing.filter((rule) => rule.group === group).map((rule) => rule.priority)) + 1
}

function probeSummary(result: OpenApiProbe['results'][number]) {
  if (result.status === 'SUCCESS') return `HTTP ${result.httpStatus} · OpenAPI ${result.specificationVersion} · ${result.operationCount} операций · ${result.schemaCount} DTO`
  return `${result.status}${result.httpStatus ? ` · HTTP ${result.httpStatus}` : ''} · ${result.error ?? 'Источник недоступен'}`
}
