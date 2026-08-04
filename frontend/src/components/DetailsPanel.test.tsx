import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import { api } from '../lib/api'
import type { GraphEdge, OpenApiRelationContract, GraphNode, ServiceDetails, ServiceRelation } from '../types/api'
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

  it('shows ambiguous REST operation and renders request and response DTO after manual selection', async () => {
    const edge: GraphEdge = { id: 'relation-rest', source: 'application-service', target: 'document-service', protocols: ['REST'], confidence: 'HIGH', summary: { restIntegrationCount: 1, destinationCount: 0 } }
    const relation: ServiceRelation = {
      id: edge.id, sourceServiceId: edge.source, targetServiceId: edge.target, protocols: ['REST'], confidence: 'HIGH', diagnostics: [], messagingDetails: [],
      restDetails: [{ integrationKey: 'document-service', baseUrlRaw: 'http://document-service', confidence: 100, source: { serviceId: edge.source, relativeFilePath: 'application.yml', yamlPath: 'integration.document-service.base-url' }, endpointTemplates: [{ propertyName: 'document', rawValue: '${integration.document-service.base-url}/documents/${id}' }] }],
    }
    const ambiguous: OpenApiRelationContract = {
      available: true, message: null, collectionId: 'collection-1', collectionNumber: 2, catalogRevisionId: 'revision-1', relationId: edge.id,
      restCalls: [{ restDetailKey: 'key', targetServiceId: edge.target, rawPath: '/documents/${id}', normalizedPath: '/documents/{}', status: 'AMBIGUOUS_HTTP_METHOD', manuallyResolved: false, selectedOperation: null, candidates: [
        { id: 'get-document', method: 'GET', path: '/documents/{id}', operationId: 'getDocument', summary: 'Получить документ', deprecated: false },
        { id: 'delete-document', method: 'DELETE', path: '/documents/{id}', operationId: 'deleteDocument', summary: 'Удалить документ', deprecated: false },
      ] }],
    }
    const resolved: OpenApiRelationContract = { ...ambiguous, restCalls: [{ ...ambiguous.restCalls[0], status: 'MANUALLY_RESOLVED', manuallyResolved: true, selectedOperation: {
      operation: ambiguous.restCalls[0].candidates[0], description: null, parameters: [],
      requestBodies: [{ contentType: 'application/json', schema: { type: 'object', required: ['id'], properties: { id: { type: 'string', format: 'uuid' } } } }],
      responseBodies: [{ statusCode: '200', contentType: 'application/json', schema: { type: 'array', items: { oneOf: [{ type: 'string' }, { type: 'object', properties: { code: { type: 'string' } } }] } } }],
    } }] }
    vi.spyOn(api, 'relation').mockResolvedValue(relation)
    vi.spyOn(api, 'relationOpenApiContract').mockResolvedValue(ambiguous)
    const select = vi.spyOn(api, 'overrideRelationOpenApiOperation').mockResolvedValue(resolved)
    const user = userEvent.setup()
    render(<QueryClientProvider client={new QueryClient()}><DetailsPanel catalogId="catalog-test" revisionId="revision-1" edges={[edge]} onClose={vi.fn()} onMakeRoot={vi.fn()} /></QueryClientProvider>)

    expect(await screen.findByText('Нужен HTTP-метод')).toBeVisible()
    await user.click(screen.getByRole('button', { name: /GET.*Получить документ/ }))
    expect(select).toHaveBeenCalledWith('catalog-test', edge.id, 'collection-1', 'key', 'get-document', 'revision-1')
    expect(await screen.findByText(/Request DTO/)).toBeVisible()
    expect(screen.getByText('id')).toBeVisible()
    expect(screen.getByText('Обязательное')).toBeVisible()
    expect(screen.getByText(/HTTP 200/)).toBeVisible()
    expect(screen.getByLabelText('Детали выбранного элемента')).toHaveClass('details-panel--relation')
    expect(screen.getByText('oneOf · 2 вариантов')).toBeInTheDocument()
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
