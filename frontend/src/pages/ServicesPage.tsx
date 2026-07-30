import { useQuery } from '@tanstack/react-query'
import { AlertTriangle, Box, ChevronRight, Search } from 'lucide-react'
import { useState } from 'react'
import { useParams } from 'react-router-dom'
import { AppShell } from '../components/AppShell'
import { ServiceDrawer } from '../components/ServiceDrawer'
import { api } from '../lib/api'
import type { ServiceSummary } from '../types/api'

export function ServicesPage() {
  const { catalogId = '' } = useParams()
  const [search, setSearch] = useState('')
  const [selectedService, setSelectedService] = useState<ServiceSummary>()
  const query = useQuery({
    queryKey: ['services', catalogId, search],
    queryFn: () => api.services(catalogId, search),
  })

  return (
    <AppShell catalogId={catalogId} title="Каталог сервисов">
      <section className="content-card">
        <div className="content-toolbar">
          <div>
            <h2>Сервисы каталога</h2>
            <p className="muted">Откройте сервис, чтобы посмотреть его исходный YAML и найденные взаимодействия.</p>
          </div>
          <label className="input-with-icon search-control">
            <Search size={17} />
            <input value={search} onChange={(event) => setSearch(event.target.value)} placeholder="Поиск по имени" />
          </label>
        </div>
        {query.isPending && <div className="empty-state">Загружаем сервисы…</div>}
        {query.isError && <div className="error-banner">{query.error.message}</div>}
        <div className="service-grid">
          {query.data?.map((service) => (
            <button
              className="service-list-card"
              key={service.id}
              type="button"
              onClick={() => setSelectedService(service)}
              aria-label={`Открыть сервис ${service.displayName}`}
            >
              <span className={`service-list-card__icon ${service.resolved ? '' : 'is-unresolved'}`}><Box size={23} /></span>
              <span className="service-list-card__content">
                <strong>{service.displayName}</strong>
                <span>{service.sourceFile ?? 'Внешняя зависимость'}</span>
              </span>
              {(service.diagnosticCounts.warning > 0 || service.diagnosticCounts.error > 0) && (
                <span className="warning-badge">
                  <AlertTriangle size={14} />
                  {service.diagnosticCounts.warning + service.diagnosticCounts.error}
                </span>
              )}
              <ChevronRight className="service-list-card__chevron" size={19} />
            </button>
          ))}
        </div>
        {query.data?.length === 0 && <div className="empty-state">Сервисы не найдены</div>}
      </section>
      {selectedService && (
        <ServiceDrawer
          catalogId={catalogId}
          service={selectedService}
          onClose={() => setSelectedService(undefined)}
        />
      )}
    </AppShell>
  )
}
