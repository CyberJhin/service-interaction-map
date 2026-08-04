import { Eye, EyeOff, LocateFixed, Network, RotateCcw, Search, X } from 'lucide-react'
import { useEffect, useMemo, useState } from 'react'
import type {
  GraphDirection,
  LayoutMode,
  RelationProtocol,
  ServiceSummary,
} from '../types/api'

export interface MapSearchNode {
  id: string
  displayName: string
  level: number
  root: boolean
  hidden: boolean
}

interface MapToolbarProps {
  services: ServiceSummary[]
  root: string
  depth: number
  direction: GraphDirection
  protocols: RelationProtocol[]
  layout: LayoutMode
  mapNodes: MapSearchNode[]
  hiddenNodes?: Array<{ id: string; displayName: string }>
  expandedNodes?: Array<{ id: string; displayName: string }>
  onRootChange: (value: string) => void
  onDepthChange: (value: number) => void
  onDirectionChange: (value: GraphDirection) => void
  onProtocolToggle: (value: RelationProtocol) => void
  onLayoutChange: (value: LayoutMode) => void
  onShowMapNode: (id: string) => void
  onHideMapNode: (id: string) => void
  onFitView: () => void
  onReset: () => void
  onRestoreHidden?: (id: string) => void
  onRestoreAllHidden?: () => void
  onCollapseExpanded?: (id: string) => void
  onCollapseAllExpanded?: () => void
}

const protocolOptions: Array<{ value: RelationProtocol; label: string }> = [
  { value: 'REST', label: 'REST' },
  { value: 'KAFKA', label: 'Kafka' },
  { value: 'RABBITMQ', label: 'RabbitMQ' },
  { value: 'MESSAGING', label: 'Очередь' },
  { value: 'UNKNOWN', label: 'Не определено' },
]

export function MapToolbar(props: MapToolbarProps) {
  const resolvedServices = useMemo(
    () => props.services.filter((service) => service.resolved),
    [props.services],
  )
  const selectedService = resolvedServices.find((service) => service.id === props.root)
  const [rootQuery, setRootQuery] = useState(selectedService?.displayName ?? props.root)
  const [rootOpen, setRootOpen] = useState(false)
  const [mapQuery, setMapQuery] = useState('')
  const [mapOpen, setMapOpen] = useState(false)
  const normalizedQuery = rootQuery.trim().toLowerCase()
  const rootOptions = resolvedServices
    .filter((service) => {
      if (!normalizedQuery) return true
      return [
        service.displayName,
        service.id,
        service.declaredName,
        service.directoryName,
      ].some((value) => value?.toLowerCase().includes(normalizedQuery))
    })
    .slice(0, 10)
  const normalizedMapQuery = mapQuery.trim().toLocaleLowerCase('ru')
  const mapOptions = useMemo(() => props.mapNodes
    .filter((node) => (
      !normalizedMapQuery
      || node.displayName.toLocaleLowerCase('ru').includes(normalizedMapQuery)
      || node.id.toLocaleLowerCase('ru').includes(normalizedMapQuery)
    ))
    .sort((left, right) => (
      left.level - right.level
      || left.displayName.localeCompare(right.displayName, 'ru')
    )), [normalizedMapQuery, props.mapNodes])
  const hiddenNodes = props.hiddenNodes ?? []
  const expandedNodes = props.expandedNodes ?? []

  useEffect(() => {
    setRootQuery(selectedService?.displayName ?? props.root)
  }, [props.root, selectedService?.displayName])

  const chooseRoot = (id: string) => {
    const service = resolvedServices.find((candidate) => candidate.id === id)
    setRootQuery(service?.displayName ?? id)
    setRootOpen(false)
    props.onRootChange(id)
  }

  const showMapNode = (id: string) => {
    props.onShowMapNode(id)
    setMapOpen(false)
  }

  return (
    <section className="map-toolbar" aria-label="Фильтры карты">
      <label className="field field--root">
        <span>Ключевой сервис</span>
        <div className="service-picker">
          <div className="input-with-icon">
            <Search size={16} />
            <input
              role="combobox"
              aria-label="Ключевой сервис"
              aria-expanded={rootOpen}
              aria-controls="root-service-options"
              autoComplete="off"
              value={rootQuery}
              onFocus={() => setRootOpen(true)}
              onBlur={() => window.setTimeout(() => setRootOpen(false), 0)}
              onChange={(event) => {
                setRootQuery(event.target.value)
                setRootOpen(true)
              }}
              onKeyDown={(event) => {
                if (event.key === 'Enter' && rootOptions[0]) {
                  event.preventDefault()
                  chooseRoot(rootOptions[0].id)
                }
                if (event.key === 'Escape') {
                  event.stopPropagation()
                  setRootOpen(false)
                }
              }}
              placeholder="Начните вводить название…"
            />
          </div>
          {rootOpen && (
            <div className="service-picker__options" id="root-service-options" role="listbox">
              {rootOptions.map((service) => (
                <button
                  type="button"
                  role="option"
                  aria-selected={service.id === props.root}
                  key={service.id}
                  onMouseDown={(event) => event.preventDefault()}
                  onClick={() => chooseRoot(service.id)}
                >
                  <strong>{service.displayName}</strong>
                  {service.directoryName && service.directoryName !== service.displayName && (
                    <small>{service.directoryName}</small>
                  )}
                </button>
              ))}
              {rootOptions.length === 0 && <span className="service-picker__empty">Сервис не найден</span>}
            </div>
          )}
        </div>
      </label>

      <fieldset className="segmented-field">
        <legend>Глубина</legend>
        <div className="segmented">
          {[1, 2, 3, 4, 5].map((value) => (
            <button
              type="button"
              key={value}
              className={props.depth === value ? 'is-active' : ''}
              onClick={() => props.onDepthChange(value)}
              aria-pressed={props.depth === value}
            >
              {value}
            </button>
          ))}
        </div>
      </fieldset>

      <fieldset className="segmented-field">
        <legend>Направление</legend>
        <div className="segmented">
          {([
            ['OUTGOING', '→'],
            ['INCOMING', '←'],
            ['BOTH', '↔'],
          ] as const).map(([value, label]) => (
            <button
              type="button"
              key={value}
              title={value}
              className={props.direction === value ? 'is-active' : ''}
              onClick={() => props.onDirectionChange(value)}
              aria-label={value}
              aria-pressed={props.direction === value}
            >
              {label}
            </button>
          ))}
        </div>
      </fieldset>

      <fieldset className="protocol-field">
        <legend>Типы связей</legend>
        <div className="protocol-list">
          {protocolOptions.map(({ value, label }) => (
            <button
              type="button"
              key={value}
              className={`protocol-chip protocol-chip--${value.toLowerCase()} ${props.protocols.includes(value) ? 'is-active' : ''}`}
              onClick={() => props.onProtocolToggle(value)}
              aria-pressed={props.protocols.includes(value)}
            >
              {label}
            </button>
          ))}
        </div>
      </fieldset>

      <label className="field field--search">
        <span>Сервис на карте</span>
        <div className="service-picker map-service-picker">
          <div className="input-with-icon">
            <Search size={16} />
            <input
              role="combobox"
              aria-label="Сервис на карте"
              aria-expanded={mapOpen}
              aria-controls="map-service-options"
              autoComplete="off"
              value={mapQuery}
              onFocus={() => setMapOpen(true)}
              onBlur={() => window.setTimeout(() => setMapOpen(false), 0)}
              onChange={(event) => {
                setMapQuery(event.target.value)
                setMapOpen(true)
              }}
              onKeyDown={(event) => {
                if (event.key === 'Enter' && mapOptions[0]) {
                  event.preventDefault()
                  showMapNode(mapOptions[0].id)
                }
                if (event.key === 'Escape') {
                  event.stopPropagation()
                  setMapOpen(false)
                }
              }}
              placeholder="Найти на текущей карте…"
            />
          </div>
          {mapOpen && (
            <div
              className="service-picker__options map-service-picker__options"
              id="map-service-options"
              role="listbox"
            >
              {mapOptions.map((node) => (
                <div
                  className={`map-service-option${node.hidden ? ' is-hidden' : ''}`}
                  key={node.id}
                >
                  <button
                    type="button"
                    className="map-service-option__focus"
                    role="option"
                    aria-selected="false"
                    onMouseDown={(event) => event.preventDefault()}
                    onClick={() => showMapNode(node.id)}
                  >
                    <strong title={node.displayName}>{node.displayName}</strong>
                    <small>
                      {node.root
                        ? 'Ключевой сервис'
                        : node.hidden
                          ? 'Скрыт · вернуть и показать'
                          : `Уровень ${node.level} · показать`}
                    </small>
                  </button>
                  {!node.root && (
                    <button
                      type="button"
                      className="map-service-option__visibility"
                      aria-label={node.hidden
                        ? `Вернуть ${node.displayName} на карту`
                        : `Скрыть ${node.displayName}`}
                      title={node.hidden ? 'Вернуть на карту' : 'Скрыть с карты'}
                      onMouseDown={(event) => event.preventDefault()}
                      onClick={() => {
                        if (node.hidden) {
                          props.onShowMapNode(node.id)
                        } else {
                          props.onHideMapNode(node.id)
                        }
                      }}
                    >
                      {node.hidden ? <Eye size={15} /> : <EyeOff size={15} />}
                    </button>
                  )}
                </div>
              ))}
              {mapOptions.length === 0 && (
                <span className="service-picker__empty">
                  На текущей карте сервис не найден
                </span>
              )}
            </div>
          )}
        </div>
      </label>

      <div className="toolbar-actions">
        {expandedNodes.length > 0 && (
          <details className="hidden-nodes-menu expanded-nodes-menu">
            <summary><Network size={15} /> Веток: {expandedNodes.length}</summary>
            <div className="hidden-nodes-menu__popover">
              {expandedNodes.map((node) => (
                <button
                  type="button"
                  key={node.id}
                  aria-label={`Свернуть ветку ${node.displayName}`}
                  onClick={() => props.onCollapseExpanded?.(node.id)}
                >
                  <span title={node.displayName}>{node.displayName}</span>
                  <X size={14} />
                </button>
              ))}
              <button
                type="button"
                className="hidden-nodes-menu__restore-all"
                onClick={props.onCollapseAllExpanded}
              >
                Свернуть все
              </button>
            </div>
          </details>
        )}
        {hiddenNodes.length > 0 && (
          <details className="hidden-nodes-menu">
            <summary><EyeOff size={15} /> Скрыто: {hiddenNodes.length}</summary>
            <div className="hidden-nodes-menu__popover">
              {hiddenNodes.map((node) => (
                <button type="button" key={node.id} onClick={() => props.onRestoreHidden?.(node.id)}>
                  <span title={node.displayName}>{node.displayName}</span>
                  <Eye size={14} />
                </button>
              ))}
              <button type="button" className="hidden-nodes-menu__restore-all" onClick={props.onRestoreAllHidden}>
                Вернуть все
              </button>
            </div>
          </details>
        )}
        <div className="segmented segmented--compact" aria-label="Режим раскладки">
          {(['RADIAL', 'LAYERED'] as const).map((mode) => (
            <button
              type="button"
              key={mode}
              className={props.layout === mode ? 'is-active' : ''}
              onClick={() => props.onLayoutChange(mode)}
            >
              {mode === 'RADIAL' ? 'Радиально' : 'Слои'}
            </button>
          ))}
        </div>
        <button className="icon-button" onClick={props.onFitView} aria-label="Вписать карту">
          <LocateFixed size={18} />
        </button>
        <button className="icon-button" onClick={props.onReset} aria-label="Сбросить фильтры">
          <RotateCcw size={18} />
        </button>
      </div>
    </section>
  )
}
