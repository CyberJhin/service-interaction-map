import { useQueries, useQuery } from '@tanstack/react-query'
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
import type { GraphEdge, GraphNode, ServiceRelation } from '../types/api'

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
    <aside className="details-panel" aria-label="Детали выбранного элемента">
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
                {query.data && <RelationDetails relation={query.data} />}
              </section>
            )
          })}
        </>
      )}
    </aside>
  )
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
