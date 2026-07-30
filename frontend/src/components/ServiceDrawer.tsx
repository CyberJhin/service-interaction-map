import { useQuery } from '@tanstack/react-query'
import {
  AlertTriangle,
  ArrowRight,
  Box,
  Braces,
  CircleHelp,
  FileCode2,
  MessageSquareText,
  Network,
  X,
} from 'lucide-react'
import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { api } from '../lib/api'
import type { ServiceSummary } from '../types/api'
import { YamlCodeViewer } from './YamlCodeViewer'

interface ServiceDrawerProps {
  catalogId: string
  service: ServiceSummary
  onClose: () => void
}

type DrawerTab = 'overview' | 'source'

export function ServiceDrawer({ catalogId, service, onClose }: ServiceDrawerProps) {
  const [tab, setTab] = useState<DrawerTab>('overview')
  const detailsQuery = useQuery({
    queryKey: ['service-details', catalogId, service.id],
    queryFn: () => api.service(catalogId, service.id),
  })
  const sourceQuery = useQuery({
    queryKey: ['service-source', catalogId, service.id],
    queryFn: () => api.serviceSource(catalogId, service.id),
    enabled: tab === 'source' && service.resolved,
  })

  useEffect(() => {
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'Escape') onClose()
    }
    window.addEventListener('keydown', onKeyDown)
    return () => window.removeEventListener('keydown', onKeyDown)
  }, [onClose])

  return (
    <div className="service-drawer-layer" onMouseDown={(event) => {
      if (event.target === event.currentTarget) onClose()
    }}>
      <aside
        className="service-drawer"
        role="dialog"
        aria-modal="true"
        aria-labelledby="service-drawer-title"
      >
        <header className="service-drawer__header">
          <span className={`service-drawer__icon ${service.resolved ? '' : 'is-unresolved'}`}>
            {service.resolved ? <Box size={21} /> : <CircleHelp size={21} />}
          </span>
          <div>
            <p className="eyebrow">{service.resolved ? 'Сервис каталога' : 'Внешняя зависимость'}</p>
            <h2 id="service-drawer-title">{service.displayName}</h2>
            <span>{service.sourceFile ?? 'Исходный конфиг отсутствует в архиве'}</span>
          </div>
          <button className="icon-button" type="button" onClick={onClose} aria-label="Закрыть карточку сервиса">
            <X size={18} />
          </button>
        </header>

        <div className="service-drawer__tabs" role="tablist" aria-label="Разделы карточки сервиса">
          <button
            className={tab === 'overview' ? 'is-active' : ''}
            type="button"
            role="tab"
            aria-selected={tab === 'overview'}
            onClick={() => setTab('overview')}
          >
            <Network size={16} /> Обзор
          </button>
          <button
            className={tab === 'source' ? 'is-active' : ''}
            type="button"
            role="tab"
            aria-selected={tab === 'source'}
            onClick={() => setTab('source')}
          >
            <FileCode2 size={16} /> config.yaml
          </button>
        </div>

        <div className="service-drawer__body">
          {tab === 'overview' && (
            <>
              {detailsQuery.isPending && <div className="panel-loading">Загружаем сведения о сервисе…</div>}
              {detailsQuery.isError && <div className="error-banner">{detailsQuery.error.message}</div>}
              {detailsQuery.data && (
                <div className="service-overview">
                  <dl className="service-overview__facts">
                    <OverviewFact label="Canonical ID" value={detailsQuery.data.service.id} />
                    <OverviewFact label="Имя из YAML" value={detailsQuery.data.service.declaredName ?? 'Не задано'} />
                    <OverviewFact label="Директория" value={detailsQuery.data.service.directoryName ?? 'Внешняя система'} />
                    <OverviewFact label="Исходный файл" value={detailsQuery.data.service.sourceFile ?? 'Отсутствует'} />
                  </dl>

                  <div className="service-overview__stats">
                    <OverviewStat label="Входящих связей" value={detailsQuery.data.incomingRelations.length} />
                    <OverviewStat label="Исходящих связей" value={detailsQuery.data.outgoingRelations.length} />
                    <OverviewStat label="REST-интеграций" value={detailsQuery.data.restIntegrations.length} icon={<Braces size={16} />} />
                    <OverviewStat label="Очередей" value={detailsQuery.data.messageBindings.length} icon={<MessageSquareText size={16} />} />
                  </div>

                  {detailsQuery.data.aliases.length > 0 && (
                    <OverviewSection title="Алиасы">
                      <div className="service-overview__chips">
                        {detailsQuery.data.aliases.map((alias) => <code key={alias}>{alias}</code>)}
                      </div>
                    </OverviewSection>
                  )}

                  {detailsQuery.data.messageBindings.length > 0 && (
                    <OverviewSection title={`Bindings · ${detailsQuery.data.messageBindings.length}`}>
                      <div className="service-overview__bindings">
                        {detailsQuery.data.messageBindings.map((binding) => (
                          <article key={binding.bindingName}>
                            <strong>{binding.bindingName}</strong>
                            <code>{binding.destination}</code>
                            <span>{binding.direction} · {binding.brokerType}</span>
                          </article>
                        ))}
                      </div>
                    </OverviewSection>
                  )}

                  {detailsQuery.data.diagnostics.length > 0 && (
                    <OverviewSection title={`Предупреждения · ${detailsQuery.data.diagnostics.length}`}>
                      <div className="service-overview__diagnostics">
                        {detailsQuery.data.diagnostics.map((diagnostic, index) => (
                          <article key={`${diagnostic.code}-${index}`}>
                            <AlertTriangle size={15} />
                            <div><strong>{diagnostic.code}</strong><span>{diagnostic.message}</span></div>
                          </article>
                        ))}
                      </div>
                    </OverviewSection>
                  )}

                  <Link
                    className="primary-button service-overview__map-link"
                    to={`/catalogs/${catalogId}/map?root=${encodeURIComponent(service.id)}`}
                  >
                    Открыть ключевым на карте <ArrowRight size={16} />
                  </Link>
                </div>
              )}
            </>
          )}

          {tab === 'source' && !service.resolved && (
            <div className="service-source-empty">
              <CircleHelp size={28} />
              <h3>Локального YAML нет</h3>
              <p>
                Этот сервис найден как внешняя зависимость. Его конфигурации нет в загруженном архиве,
                поэтому показать исходный файл невозможно.
              </p>
            </div>
          )}
          {tab === 'source' && service.resolved && sourceQuery.isPending && (
            <div className="panel-loading">Читаем исходный YAML из архива…</div>
          )}
          {tab === 'source' && sourceQuery.isError && (
            <div className="error-banner">{sourceQuery.error.message}</div>
          )}
          {tab === 'source' && sourceQuery.data && <YamlCodeViewer source={sourceQuery.data} />}
        </div>
      </aside>
    </div>
  )
}

function OverviewFact({ label, value }: { label: string; value: string }) {
  return <div><dt>{label}</dt><dd title={value}>{value}</dd></div>
}

function OverviewStat({
  label,
  value,
  icon,
}: {
  label: string
  value: number
  icon?: React.ReactNode
}) {
  return <article>{icon}<strong>{value}</strong><span>{label}</span></article>
}

function OverviewSection({ title, children }: { title: string; children: React.ReactNode }) {
  return <section className="service-overview__section"><h3>{title}</h3>{children}</section>
}
