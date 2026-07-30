import { Braces, Download, FileImage, FileType2, X } from 'lucide-react'
import { toPng, toSvg } from 'html-to-image'
import { useState } from 'react'
import { exportFilter } from '../lib/export'

interface ExportDialogProps {
  open: boolean
  onClose: () => void
  captureElement: HTMLElement | null
  catalogId: string
  catalogName?: string
  root: string
  jsonUrl: string
}

export function ExportDialog({
  open,
  onClose,
  captureElement,
  catalogId,
  catalogName,
  root,
  jsonUrl,
}: ExportDialogProps) {
  const [background, setBackground] = useState<'white' | 'transparent'>('white')
  const [scale, setScale] = useState<1 | 2>(2)
  const [includeTitle, setIncludeTitle] = useState(true)
  const [includeLegend, setIncludeLegend] = useState(true)
  const [pending, setPending] = useState<'png' | 'svg' | null>(null)
  const [error, setError] = useState<string | null>(null)

  if (!open) return null

  const exportImage = async (format: 'png' | 'svg') => {
    if (!captureElement) return
    setPending(format)
    setError(null)
    const cleanup = addDecorations(
      captureElement,
      catalogName ?? 'Service Interaction Map',
      root,
      includeTitle,
      includeLegend,
    )
    try {
      const options = {
        backgroundColor: background === 'white' ? '#ffffff' : undefined,
        pixelRatio: format === 'png' ? scale : 1,
        cacheBust: true,
        filter: exportFilter,
      }
      const dataUrl = format === 'png'
        ? await toPng(captureElement, options)
        : await toSvg(captureElement, options)
      download(dataUrl, `${safeName(catalogName ?? catalogId)}-${safeName(root)}.${format}`)
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : 'Не удалось экспортировать карту')
    } finally {
      cleanup()
      setPending(null)
    }
  }

  return (
    <div className="modal-backdrop" role="presentation" onMouseDown={(event) => {
      if (event.target === event.currentTarget) onClose()
    }}>
      <section className="action-dialog export-dialog" role="dialog" aria-modal="true" aria-labelledby="export-title">
        <button className="icon-button action-dialog__close" onClick={onClose} aria-label="Закрыть экспорт">
          <X size={18} />
        </button>
        <span className="details-panel__icon"><Download size={20} /></span>
        <p className="eyebrow">Текущий вид карты</p>
        <h2 id="export-title">Экспорт</h2>
        <p className="muted">Browser controls и открытая панель деталей не попадут в изображение.</p>

        <div className="export-options">
          <fieldset className="segmented-field">
            <legend>Фон</legend>
            <div className="segmented">
              <button className={background === 'white' ? 'is-active' : ''} onClick={() => setBackground('white')}>Белый</button>
              <button className={background === 'transparent' ? 'is-active' : ''} onClick={() => setBackground('transparent')}>Прозрачный</button>
            </div>
          </fieldset>
          <fieldset className="segmented-field">
            <legend>PNG scale</legend>
            <div className="segmented">
              <button className={scale === 1 ? 'is-active' : ''} onClick={() => setScale(1)}>1×</button>
              <button className={scale === 2 ? 'is-active' : ''} onClick={() => setScale(2)}>2×</button>
            </div>
          </fieldset>
          <label className="checkbox-field">
            <input type="checkbox" checked={includeTitle} onChange={(event) => setIncludeTitle(event.target.checked)} />
            Заголовок
          </label>
          <label className="checkbox-field">
            <input type="checkbox" checked={includeLegend} onChange={(event) => setIncludeLegend(event.target.checked)} />
            Легенда
          </label>
        </div>

        {error && <div className="error-banner">{error}</div>}
        <div className="export-actions">
          <button className="export-action" disabled={pending !== null} onClick={() => exportImage('png')}>
            <span><FileImage size={20} /></span>
            <div><strong>PNG</strong><small>Растровое изображение {scale}×</small></div>
          </button>
          <button className="export-action" disabled={pending !== null} onClick={() => exportImage('svg')}>
            <span><FileType2 size={20} /></span>
            <div><strong>SVG</strong><small>Векторный контейнер с HTML-текстом</small></div>
          </button>
          <a className="export-action" href={jsonUrl} download>
            <span><Braces size={20} /></span>
            <div><strong>JSON</strong><small>Нормализованный граф backend</small></div>
          </a>
        </div>
        {pending && <div className="panel-loading">Подготавливаем {pending.toUpperCase()}…</div>}
      </section>
    </div>
  )
}

function addDecorations(
  target: HTMLElement,
  title: string,
  root: string,
  includeTitle: boolean,
  includeLegend: boolean,
) {
  const elements: HTMLElement[] = []
  if (includeTitle) {
    const heading = document.createElement('div')
    heading.className = 'export-decoration export-decoration--title'
    heading.innerHTML = `<strong>${escapeHtml(title)}</strong><span>Ключевой сервис: ${escapeHtml(root)}</span>`
    target.append(heading)
    elements.push(heading)
  }
  if (includeLegend) {
    const legend = document.createElement('div')
    legend.className = 'export-decoration export-decoration--legend'
    legend.innerHTML = [
      ['rest', 'REST'],
      ['kafka', 'Kafka'],
      ['rabbitmq', 'RabbitMQ'],
      ['messaging', 'Очередь'],
      ['unknown', 'Не определено'],
    ].map(([kind, label]) => `<span class="protocol-badge protocol-badge--${kind}">${label}</span>`).join('')
    target.append(legend)
    elements.push(legend)
  }
  return () => elements.forEach((element) => element.remove())
}

function download(url: string, filename: string) {
  const anchor = document.createElement('a')
  anchor.href = url
  anchor.download = filename
  anchor.click()
}

function safeName(value: string) {
  return value.trim().toLowerCase().replace(/[^a-zа-я0-9-]+/gi, '-').replace(/^-|-$/g, '') || 'service-map'
}

function escapeHtml(value: string) {
  const element = document.createElement('span')
  element.textContent = value
  return element.innerHTML
}
