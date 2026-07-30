import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import { api } from '../lib/api'
import type { GraphNode, ServiceDetails } from '../types/api'
import { DetailsPanel } from './DetailsPanel'

const node: GraphNode = {
  id: 'application-service',
  displayName: 'application-service',
  level: 0,
  resolved: true,
  declaredName: 'application-service',
  directoryName: 'application-service',
  diagnosticCounts: { warning: 1, error: 0 },
}

const details: ServiceDetails = {
  service: {
    id: 'application-service',
    displayName: 'application-service',
    resolved: true,
    declaredName: 'application-service',
    directoryName: 'application-service',
    sourceFile: 'application-service/config.yaml',
    diagnosticCounts: { warning: 1, error: 0 },
  },
  aliases: ['application-service'],
  restIntegrations: [],
  messageBindings: [],
  incomingRelations: [],
  outgoingRelations: [{
    id: 'relation-1',
    sourceServiceId: 'application-service',
    targetServiceId: 'document-service',
    protocols: ['REST'],
    restDetails: [],
    messagingDetails: [],
    confidence: 'HIGH',
    diagnostics: [],
  }],
  diagnostics: [{
    code: 'REST_TARGET_UNRESOLVED',
    severity: 'WARNING',
    message: 'Target is missing',
    serviceId: 'application-service',
    source: null,
    context: {},
  }],
}

describe('DetailsPanel', () => {
  it('loads service details and exposes root and expansion actions', async () => {
    vi.spyOn(api, 'service').mockResolvedValue(details)
    const onMakeRoot = vi.fn()
    const onToggleExpansion = vi.fn()
    const user = userEvent.setup()

    render(
      <QueryClientProvider client={new QueryClient()}>
        <DetailsPanel
          catalogId="catalog-test"
          node={node}
          onClose={vi.fn()}
          onMakeRoot={onMakeRoot}
          onToggleExpansion={onToggleExpansion}
          canExpandNode
        />
      </QueryClientProvider>,
    )

    expect(await screen.findByText('application-service/config.yaml')).toBeInTheDocument()
    expect(screen.getByText('REST_TARGET_UNRESOLVED')).toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: /Сделать ключевым/ }))
    await user.click(screen.getByRole('button', { name: /Раскрыть соседей/ }))

    expect(onMakeRoot).toHaveBeenCalledWith('application-service')
    expect(onToggleExpansion).toHaveBeenCalledWith('application-service')
    expect(screen.queryByRole('button', { name: 'Только соседи' })).not.toBeInTheDocument()
  })

  it('shows a stable exhausted state instead of a meaningless collapse action', async () => {
    vi.spyOn(api, 'service').mockResolvedValue(details)

    render(
      <QueryClientProvider client={new QueryClient()}>
        <DetailsPanel
          catalogId="catalog-test"
          node={node}
          onClose={vi.fn()}
          onMakeRoot={vi.fn()}
          onToggleExpansion={vi.fn()}
          canExpandNode
          exhausted
        />
      </QueryClientProvider>,
    )

    const action = await screen.findByRole('button', { name: 'Все соседи показаны' })
    expect(action).toBeDisabled()
    expect(screen.queryByRole('button', { name: 'Свернуть ветку' })).not.toBeInTheDocument()
  })
})
