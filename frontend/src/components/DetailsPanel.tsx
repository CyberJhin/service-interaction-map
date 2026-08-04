import { useMutation, useQueries, useQuery, useQueryClient } from '@tanstack/react-query'
import {
  AlertTriangle,
  ArrowRight,
  Box,
  Braces,
  CircleHelp,
  EyeOff,
  Info,
  MessageSquareText,
  Network,
  RadioTower,
  UnfoldVertical,
  X,
} from 'lucide-react'
import { api } from '../lib/api'
import type { GraphEdge, GraphNode, OpenApiOperationSummary, OpenApiRestContract, ServiceRelation } from '../types/api'

interface DetailsPanelProps {
  catalogId: string
  revisionId?: string
  node?: GraphNode
  edges?: GraphEdge[]
  onClose: () => void
  onMakeRoot: (serviceId: string) => void
  onToggleExpansion?: (serviceId: string) => void
  canExpandNode?: boolean
  expanded?: boolean
  updating?: boolean
  exhausted?: boolean
  onHideNode?: (serviceId: string) => void
  canHideNode?: boolean
}

export function DetailsPanel({
  catalogId,
  revisionId,
  node,
  edges,
  onClose,
  onMakeRoot,
  onToggleExpansion,
  canExpandNode = false,
  expanded = false,
  updating = false,
  exhausted = false,
  onHideNode,
  canHideNode = true,
}: DetailsPanelProps) {
  const externalMessaging = Boolean(node?.id.startsWith('external:messaging:'))
  const serviceQuery = useQuery({
    queryKey: ['service-details', catalogId, revisionId, node?.id],
    queryFn: () => api.service(catalogId, node!.id, revisionId),
    enabled: Boolean(node),
  })
  const relationQueries = useQueries({
    queries: (edges ?? []).map((edge) => ({
      queryKey: ['relation-details', catalogId, revisionId, edge.id],
      queryFn: () => api.relation(catalogId, edge.id, revisionId),
    })),
  })
  const edgeTitle = edges?.length ? relationGroupTitle(edges) : ''

  return (
    <aside className={`details-panel${edges ? ' details-panel--relation' : ''}`} aria-label="Детали выбранного элемента">
      <button className="icon-button details-panel__close" onClick={onClose} aria-label="Закрыть детали">
        <X size={18} />
      </button>
      {node && (
        <>
          <span className="details-panel__icon">
            {externalMessaging ? <RadioTower size={20} /> : node.resolved ? <Box size={20} /> : <CircleHelp size={20} />}
          </span>
          <p className="eyebrow">{externalMessaging ? 'Внешний messaging endpoint' : 'Сервис'} · уровень {node.level}</p>
          <h2>{node.displayName}</h2>
          {serviceQuery.isPending && <PanelLoading />}
          {serviceQuery.isError && <div className="error-banner">{serviceQuery.error.message}</div>}
          {serviceQuery.data && (
            <>
              <dl>
                <DetailRow label="Canonical ID" value={serviceQuery.data.service.id} />
                <DetailRow label="Declared name" value={serviceQuery.data.service.declaredName ?? '—'} />
                <DetailRow label="Directory" value={serviceQuery.data.service.directoryName ?? '—'} />
                <DetailRow label="YAML" value={serviceQuery.data.service.sourceFile ?? 'Внешняя зависимость'} />
                <DetailRow label="Исходящие связи" value={String(serviceQuery.data.outgoingRelations.length)} />
                <DetailRow label="Входящие связи" value={String(serviceQuery.data.incomingRelations.length)} />
              </dl>
              <DetailSection title="Протоколы" icon={<Network size={16} />}>
                <div className="protocol-list">
                  {[...new Set([
                    ...serviceQuery.data.incomingRelations.flatMap((relation) => relation.protocols),
                    ...serviceQuery.data.outgoingRelations.flatMap((relation) => relation.protocols),
                  ])].map((protocol) => <ProtocolBadge protocol={protocol} key={protocol} />)}
                </div>
              </DetailSection>
              {serviceQuery.data.diagnostics.length > 0 && (
                <DetailSection title={`Diagnostics · ${serviceQuery.data.diagnostics.length}`} icon={<AlertTriangle size={16} />}>
                  {serviceQuery.data.diagnostics.map((diagnostic, index) => (
                    <div className="detail-diagnostic" key={`${diagnostic.code}-${index}`}>
                      <strong>{diagnostic.code}</strong>
                      <span>{diagnostic.message}</span>
                    </div>
                  ))}
                </DetailSection>
              )}
              <div className="details-panel__actions">
                {!externalMessaging && (
                  <button className="primary-button" onClick={() => onMakeRoot(node.id)}>
                    Сделать ключевым <ArrowRight size={16} />
                  </button>
                )}
                {!externalMessaging && onToggleExpansion && (
                  <button
                    className="secondary-button"
                    disabled={!canExpandNode || updating || exhausted}
                    title={updating
                      ? 'Карта обновляется'
                      : exhausted
                        ? 'Все прямые соседи уже показаны для текущих фильтров'
                      : canExpandNode
                      ? expanded
                        ? 'Убрать элементы, добавленные раскрытием этой ветки'
                        : 'Добавить прямых соседей сервиса к текущей карте'
                      : 'Последовательное раскрытие доступно для соседнего сервиса при глубине 1'}
                    onClick={() => onToggleExpansion(node.id)}
                  >
                    <UnfoldVertical size={16} />
                    {updating
                      ? 'Обновляем карту…'
                      : exhausted
                        ? 'Все соседи показаны'
                        : expanded ? 'Свернуть ветку' : 'Раскрыть соседей'}
                  </button>
                )}
                {onHideNode && (
                  <button
                    className="secondary-button"
                    disabled={!canHideNode}
                    title={canHideNode ? 'Убрать узел и его рёбра с текущей карты' : 'Ключевой сервис нельзя скрыть'}
                    onClick={() => onHideNode(node.id)}
                  >
                    <EyeOff size={16} /> Скрыть с карты
                  </button>
                )}
              </div>
            </>
          )}
        </>
      )}

      {edges && (
        <>
          <span className="details-panel__icon"><Info size={20} /></span>
          <p className="eyebrow">
            {edges.length > 1 ? `Группа связей · ${edges.length}` : 'Связь между сервисами'}
          </p>
          <h2>{edgeTitle}</h2>
          {relationQueries.map((query, index) => {
            const edge = edges[index]
            return (
              <section className="relation-direction-group" key={edge.id}>
                {edges.length > 1 && <h3>{edge.source} → {edge.target}</h3>}
                {query.isPending && <PanelLoading />}
                {query.isError && <div className="error-banner">{query.error.message}</div>}
                {query.data && <><RelationDetails relation={query.data} />{query.data.restDetails.length > 0 && <RelationContractSection catalogId={catalogId} relationId={edge.id} revisionId={revisionId} />}</>}
              </section>
            )
          })}
        </>
      )}
    </aside>
  )
}

function RelationContractSection({ catalogId, relationId, revisionId }: { catalogId: string; relationId: string; revisionId?: string }) {
  const queryClient = useQueryClient()
  const query = useQuery({
    queryKey: ['relation-openapi-contract', catalogId, revisionId, relationId],
    queryFn: () => api.relationOpenApiContract(catalogId, relationId, revisionId),
  })
  const override = useMutation({
    mutationFn: ({ call, operation }: { call: OpenApiRestContract; operation: OpenApiOperationSummary }) => api.overrideRelationOpenApiOperation(
      catalogId, relationId, query.data!.collectionId!, call.restDetailKey, operation.id, revisionId,
    ),
    onSuccess: (value) => queryClient.setQueryData(['relation-openapi-contract', catalogId, revisionId, relationId], value),
  })
  return <DetailSection title="Контракт OpenAPI" icon={<Braces size={16} />}>
    {query.isPending && <PanelLoading />}
    {query.isError && <div className="contract-state contract-state--warning">Не удалось загрузить контракт: {query.error.message}</div>}
    {query.data && !query.data.available && <div className="contract-state">{query.data.message}</div>}
    {query.data?.available && <div className="relation-contract-list">
      <p className="contract-snapshot-label">OpenAPI snapshot #{query.data.collectionNumber}</p>
      {query.data.restCalls.length === 0 && <div className="contract-state">В этой связи нет извлечённых endpoint.</div>}
      {query.data.restCalls.map((call) => <RestContractCard key={call.restDetailKey} call={call} selecting={override.isPending} onSelect={(operation) => override.mutate({ call, operation })} />)}
      {override.isError && <div className="error-banner">{override.error.message}</div>}
    </div>}
  </DetailSection>
}

function RestContractCard({ call, selecting, onSelect }: { call: OpenApiRestContract; selecting: boolean; onSelect: (operation: OpenApiOperationSummary) => void }) {
  return <article className="rest-contract-card">
    <header><div><code>{call.rawPath}</code><small>{call.normalizedPath}</small></div><span className={`contract-match-badge contract-match-badge--${call.status.toLowerCase()}`}>{contractStatusLabel(call.status)}</span></header>
    {call.status === 'DOCUMENT_UNAVAILABLE' && <div className="contract-state">OpenAPI целевого сервиса недоступен в этом snapshot.</div>}
    {call.status === 'PATH_NOT_FOUND' && <div className="contract-state">Похожий path в документации не найден.</div>}
    {call.status === 'AMBIGUOUS_HTTP_METHOD' && <div className="operation-candidates"><p>Путь найден, но HTTP-метод нельзя определить из YAML. Выберите операцию:</p>{call.candidates.map((operation) => <button type="button" disabled={selecting} key={operation.id} onClick={() => onSelect(operation)}><MethodBadge method={operation.method} /><span>{operation.path}<small>{operation.summary ?? operation.operationId ?? 'Без описания'}</small></span></button>)}</div>}
    {call.selectedOperation && <OperationContract contract={call.selectedOperation} />}
  </article>
}

function OperationContract({ contract }: { contract: NonNullable<OpenApiRestContract['selectedOperation']> }) {
  const parameters = Array.isArray(contract.parameters) ? contract.parameters as Array<Record<string, unknown>> : []
  return <div className="operation-contract">
    <div className="operation-title"><MethodBadge method={contract.operation.method} /><div><strong>{contract.operation.path}</strong><small>{contract.operation.summary ?? contract.operation.operationId ?? 'Операция без описания'}</small></div></div>
    {contract.operation.deprecated && <div className="contract-state contract-state--warning">Операция помечена deprecated.</div>}
    {parameters.length > 0 && <details><summary>Parameters · {parameters.length}</summary><div className="operation-parameters">{parameters.map((parameter, index) => <div key={`${String(parameter.name)}-${index}`}><code>{String(parameter.name ?? 'parameter')}</code><span>{String(parameter.in ?? 'unknown')}{parameter.required ? ' · required' : ''}</span></div>)}</div></details>}
    <details open={contract.requestBodies.length > 0}><summary>Request DTO · {contract.requestBodies.length}</summary>{contract.requestBodies.length === 0 ? <div className="contract-state">Тело запроса не описано.</div> : contract.requestBodies.map((body, index) => <SchemaDocument key={body.contentType} title={body.contentType} schema={body.schema} name="body" open={index === 0} />)}</details>
    <details open={contract.responseBodies.length > 0}><summary>Response DTO · {contract.responseBodies.length}</summary>{contract.responseBodies.length === 0 ? <div className="contract-state">DTO ответа не описан.</div> : contract.responseBodies.map((body, index) => <SchemaDocument key={`${body.statusCode}-${body.contentType}`} title={`HTTP ${body.statusCode} · ${body.contentType}`} schema={body.schema} name="response" open={index === 0} />)}</details>
  </div>
}

function SchemaDocument({ title, schema, name, open }: { title: string; schema: unknown; name: string; open: boolean }) {
  return <details className="schema-document" open={open}><summary><strong>{title}</strong><span>Развернуть структуру</span></summary><div className="schema-document__body"><SchemaTree schema={schema} name={name} /></div></details>
}

function SchemaTree({ schema, name, depth = 0, required = false }: { schema: unknown; name: string; depth?: number; required?: boolean }) {
  if (depth > 10) return <div className="schema-leaf"><code>{name}</code><span className="schema-type">…</span></div>
  if (!schema || typeof schema !== 'object') return <div className="schema-leaf"><code>{name}</code><span className="schema-type">{String(schema ?? 'unknown')}</span></div>
  const value = schema as Record<string, unknown>
  const type = typeof value.type === 'string' ? value.type : value.properties ? 'object' : value.oneOf ? 'oneOf' : value.allOf ? 'allOf' : value.anyOf ? 'anyOf' : 'schema'
  const requiredProperties = new Set(Array.isArray(value.required) ? value.required.map(String) : [])
  const properties = value.properties && typeof value.properties === 'object' ? Object.entries(value.properties as Record<string, unknown>) : []
  const compositions = (['allOf', 'oneOf', 'anyOf'] as const).filter((kind) => Array.isArray(value[kind]) && (value[kind] as unknown[]).length > 0)
  const enumValues = Array.isArray(value.enum) ? value.enum.map(String) : []
  const hasChildren = properties.length > 0 || value.items != null || compositions.length > 0
  const heading = <><code>{name}</code><span className="schema-badges">{required && <b className="schema-required">Обязательное</b>}<b className="schema-type">{type}{typeof value.format === 'string' ? ` · ${value.format}` : ''}</b></span></>
  if (!hasChildren) return <div className="schema-leaf">{heading}{typeof value.description === 'string' && <small>{value.description}</small>}{enumValues.length > 0 && <div className="schema-enum">{enumValues.map((item) => <span key={item}>{item}</span>)}</div>}</div>
  return <details className={`schema-node schema-node--depth-${Math.min(depth, 4)}`} open={depth === 0}><summary>{heading}</summary><div className="schema-children">{typeof value.description === 'string' && <p>{value.description}</p>}{properties.map(([property, child]) => <SchemaTree key={property} schema={child} name={property} required={requiredProperties.has(property)} depth={depth + 1} />)}{value.items != null && <SchemaTree schema={value.items} name="items" depth={depth + 1} />}{compositions.map((kind) => <details className="schema-composition" key={kind}><summary>{kind} · {(value[kind] as unknown[]).length} вариантов</summary><div>{(value[kind] as unknown[]).map((child, index) => <SchemaTree key={`${kind}-${index}`} schema={child} name={`Вариант ${index + 1}`} depth={depth + 1} />)}</div></details>)}{enumValues.length > 0 && <div className="schema-enum">{enumValues.map((item) => <span key={item}>{item}</span>)}</div>}</div></details>
}

function MethodBadge({ method }: { method: string }) { return <span className={`http-method http-method--${method.toLowerCase()}`}>{method}</span> }

function contractStatusLabel(status: OpenApiRestContract['status']) {
  return ({ MATCHED: 'Сопоставлено', MANUALLY_RESOLVED: 'Выбрано вручную', AMBIGUOUS_HTTP_METHOD: 'Нужен HTTP-метод', PATH_NOT_FOUND: 'Path не найден', DOCUMENT_UNAVAILABLE: 'Нет документа' } as const)[status]
}

function RelationDetails({ relation }: { relation: ServiceRelation }) {
  return (
    <>
      <div className="protocol-list detail-protocols">
        {relation.protocols.map((protocol) => <ProtocolBadge protocol={protocol} key={protocol} />)}
      </div>
      <dl>
        <DetailRow label="Направление" value={`${relation.sourceServiceId} → ${relation.targetServiceId}`} />
        <DetailRow label="Confidence" value={relation.confidence} />
      </dl>
      {relation.restDetails.length > 0 && (
        <DetailSection title={`REST · ${relation.restDetails.length}`} icon={<Braces size={16} />}>
          {relation.restDetails.map((detail) => (
            <article className="technical-detail" key={`${detail.integrationKey}-${detail.source.yamlPath}`}>
              <strong>{detail.integrationKey}</strong>
              <code>{detail.baseUrlRaw}</code>
              <small>{detail.source.relativeFilePath} · {detail.source.yamlPath}</small>
              {detail.endpointTemplates.length > 0 && (
                <details>
                  <summary>Endpoints · {detail.endpointTemplates.length}</summary>
                  <div className="endpoint-list">
                    {detail.endpointTemplates.map((endpoint) => (
                      <div key={endpoint.propertyName}>
                        <span>{endpoint.propertyName}</span>
                        <code>{endpoint.rawValue}</code>
                      </div>
                    ))}
                  </div>
                </details>
              )}
            </article>
          ))}
        </DetailSection>
      )}
      {relation.messagingDetails.length > 0 && (
        <DetailSection title={`Messaging · ${relation.messagingDetails.length}`} icon={<MessageSquareText size={16} />}>
          {relation.messagingDetails.map((detail) => (
            <article className="technical-detail" key={`${detail.destination}-${detail.producerBinding}-${detail.consumerBinding}`}>
              <strong>{detail.destination}</strong>
              <div className="binding-flow">
                <div>
                  <span>Producer</span>
                  <code>{detail.producerBinding ?? 'Внешний producer'}</code>
                  <small>{detail.producerBinder ?? detail.brokerType}</small>
                </div>
                <ArrowRight size={16} />
                <div>
                  <span>Consumer</span>
                  <code>{detail.consumerBinding ?? 'Внешний consumer'}</code>
                  <small>{detail.consumerGroup ?? detail.consumerBinder ?? detail.brokerType}</small>
                </div>
              </div>
              <small>{detail.producerSource?.relativeFilePath ?? 'Внешняя система'} → {detail.consumerSource?.relativeFilePath ?? 'Внешняя система'}</small>
            </article>
          ))}
        </DetailSection>
      )}
      {relation.diagnostics.length > 0 && (
        <DetailSection title="Diagnostics" icon={<AlertTriangle size={16} />}>
          {relation.diagnostics.map((diagnostic, index) => (
            <div className="detail-diagnostic" key={`${diagnostic.code}-${index}`}>
              <strong>{diagnostic.code}</strong>
              <span>{diagnostic.message}</span>
            </div>
          ))}
        </DetailSection>
      )}
    </>
  )
}

function relationGroupTitle(edges: GraphEdge[]) {
  const first = edges[0]
  const reciprocal = edges.some((edge) => (
    edge.source === first.target && edge.target === first.source
  ))
  return reciprocal
    ? `${first.source} ↔ ${first.target}`
    : `${first.source} → ${first.target}`
}

function PanelLoading() {
  return <div className="panel-loading">Загружаем технические детали…</div>
}

function DetailRow({ label, value }: { label: string; value: string }) {
  return <div><dt>{label}</dt><dd title={value}>{value}</dd></div>
}

function DetailSection({
  title,
  icon,
  children,
}: {
  title: string
  icon: React.ReactNode
  children: React.ReactNode
}) {
  return (
    <section className="detail-section">
      <h3>{icon}{title}</h3>
      {children}
    </section>
  )
}

function ProtocolBadge({ protocol }: { protocol: string }) {
  const label = protocol === 'RABBITMQ'
    ? 'RabbitMQ'
    : protocol === 'MESSAGING'
      ? 'Очередь'
      : protocol === 'UNKNOWN' ? 'Не определено' : protocol
  return (
    <span className={`protocol-chip protocol-chip--${protocol.toLowerCase()} is-active`}>
      {label}
    </span>
  )
}
