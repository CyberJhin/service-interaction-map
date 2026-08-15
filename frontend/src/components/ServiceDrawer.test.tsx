import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import { describe, expect, it, vi } from 'vitest'
import { api } from '../lib/api'
import type { ServiceDetails, ServiceSource, ServiceSummary } from '../types/api'
import { ServiceDrawer } from './ServiceDrawer'

const service: ServiceSummary = {
  id: 'orders-service',
  displayName: 'orders-service',
  resolved: true,
  declaredName: 'orders-service',
  directoryName: 'orders-service',
  sourceFile: 'orders-service/config.yaml',
  diagnosticCounts: { warning: 0, error: 0 },
}

const details: ServiceDetails = {
  service,
  aliases: [],
  restIntegrations: [],
  messageBindings: [{
    ownerServiceId: 'orders-service',
    bindingName: 'orders-out-0',
    destination: 'orders.events',
    direction: 'PRODUCER',
    binderName: 'rabbit',
    brokerType: 'RABBITMQ',
    group: null,
  }],
  incomingRelations: [],
  outgoingRelations: [],
  diagnostics: [],
}

const source: ServiceSource = {
  serviceId: 'orders-service',
  relativeFilePath: 'orders-service/config.yaml',
  language: 'yaml',
  content: 'spring:\n  application:\n    name: orders-service\n',
  sizeBytes: 48,
  lineCount: 4,
  redacted: true,
}

describe('ServiceDrawer', () => {
  it('loads source lazily when the config tab is opened', async () => {
    vi.spyOn(api, 'service').mockResolvedValue(details)
    const sourceRequest = vi.spyOn(api, 'serviceSource').mockResolvedValue(source)
    const user = userEvent.setup()
    renderDrawer()

    expect(await screen.findByText('orders.events')).toBeInTheDocument()
    expect(sourceRequest).not.toHaveBeenCalled()

    await user.click(screen.getByRole('tab', { name: /config\.yaml/ }))

    expect(await screen.findByLabelText('Исходный YAML orders-service/config.yaml')).toBeInTheDocument()
    expect(sourceRequest).toHaveBeenCalledWith('catalog-test', 'orders-service')
  })

  it('closes with Escape', async () => {
    vi.spyOn(api, 'service').mockResolvedValue(details)
    vi.spyOn(api, 'serviceSource').mockResolvedValue(source)
    const onClose = vi.fn()
    const user = userEvent.setup()
    renderDrawer(onClose)

    await user.keyboard('{Escape}')

    await waitFor(() => expect(onClose).toHaveBeenCalledOnce())
  })
})

function renderDrawer(onClose = vi.fn()) {
  const client = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  })
  return render(
    <MemoryRouter>
      <QueryClientProvider client={client}>
        <ServiceDrawer catalogId="catalog-test" service={service} onClose={onClose} />
      </QueryClientProvider>
    </MemoryRouter>,
  )
}
