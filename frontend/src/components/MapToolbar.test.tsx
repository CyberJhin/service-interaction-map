import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import { MapToolbar } from './MapToolbar'
import type { ServiceSummary } from '../types/api'

const services: ServiceSummary[] = [
  {
    id: 'application-service',
    displayName: 'application-service',
    resolved: true,
    declaredName: 'application-service',
    directoryName: 'application-service',
    sourceFile: 'application-service/config.yaml',
    diagnosticCounts: { warning: 0, error: 0 },
  },
  {
    id: 'document-service',
    displayName: 'document-service',
    resolved: true,
    declaredName: 'document-service',
    directoryName: 'document-service',
    sourceFile: 'document-service/config.yaml',
    diagnosticCounts: { warning: 1, error: 0 },
  },
]

describe('MapToolbar', () => {
  it('changes root, depth and direction controls', async () => {
    const user = userEvent.setup()
    const onRootChange = vi.fn()
    const onDepthChange = vi.fn()
    const onDirectionChange = vi.fn()

    renderToolbar({ onRootChange, onDepthChange, onDirectionChange })

    const picker = screen.getByRole('combobox', { name: 'Ключевой сервис' })
    await user.clear(picker)
    await user.type(picker, 'document')
    await user.click(screen.getByRole('option', { name: 'document-service' }))
    await user.click(screen.getByRole('button', { name: '2' }))
    await user.click(screen.getByRole('button', { name: 'OUTGOING' }))

    expect(onRootChange).toHaveBeenCalledWith('document-service')
    expect(onDepthChange).toHaveBeenCalledWith(2)
    expect(onDirectionChange).toHaveBeenCalledWith('OUTGOING')
  })

  it('restores hidden services from the toolbar', async () => {
    const user = userEvent.setup()
    const onRestoreHidden = vi.fn()
    const onRestoreAllHidden = vi.fn()

    renderToolbar({
      hiddenNodes: [{ id: 'document-service', displayName: 'document-service' }],
      onRestoreHidden,
      onRestoreAllHidden,
    })

    await user.click(screen.getByText('Скрыто: 1'))
    await user.click(screen.getByRole('button', { name: 'document-service' }))
    expect(onRestoreHidden).toHaveBeenCalledWith('document-service')

    await user.click(screen.getByRole('button', { name: 'Вернуть все' }))
    expect(onRestoreAllHidden).toHaveBeenCalledOnce()
  })

  it('collapses one or all progressively expanded services', async () => {
    const user = userEvent.setup()
    const onCollapseExpanded = vi.fn()
    const onCollapseAllExpanded = vi.fn()

    renderToolbar({
      depth: 1,
      expandedNodes: [{ id: 'document-service', displayName: 'document-service' }],
      onCollapseExpanded,
      onCollapseAllExpanded,
    })

    await user.click(screen.getByText('Веток: 1'))
    await user.click(screen.getByRole('button', { name: 'Свернуть ветку document-service' }))
    expect(onCollapseExpanded).toHaveBeenCalledWith('document-service')

    await user.click(screen.getByRole('button', { name: 'Свернуть все' }))
    expect(onCollapseAllExpanded).toHaveBeenCalledOnce()
  })

  it('toggles protocol chips and exposes reset actions', async () => {
    const user = userEvent.setup()
    const onProtocolToggle = vi.fn()
    const onReset = vi.fn()

    renderToolbar({ onProtocolToggle, onReset })

    const kafka = screen.getByRole('button', { name: 'Kafka' })
    const messaging = screen.getByRole('button', { name: 'Очередь' })
    expect(kafka).toHaveAttribute('aria-pressed', 'true')
    expect(messaging).toHaveAttribute('aria-pressed', 'false')
    await user.click(kafka)
    await user.click(messaging)
    await user.click(screen.getByRole('button', { name: 'Сбросить фильтры' }))

    expect(onProtocolToggle).toHaveBeenCalledWith('KAFKA')
    expect(onProtocolToggle).toHaveBeenCalledWith('MESSAGING')
    expect(onReset).toHaveBeenCalledOnce()
  })
})

function renderToolbar(overrides: Partial<React.ComponentProps<typeof MapToolbar>>) {
  render(
    <MapToolbar
      services={services}
      root="application-service"
      depth={3}
      direction="BOTH"
      protocols={['REST', 'KAFKA']}
      layout="RADIAL"
      search=""
      onRootChange={vi.fn()}
      onDepthChange={vi.fn()}
      onDirectionChange={vi.fn()}
      onProtocolToggle={vi.fn()}
      onLayoutChange={vi.fn()}
      onSearchChange={vi.fn()}
      onFitView={vi.fn()}
      onReset={vi.fn()}
      {...overrides}
    />,
  )
}
