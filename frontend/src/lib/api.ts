import type {
  CatalogImportResponse,
  CatalogStatusResponse,
  GraphDirection,
  GraphResponse,
  LayoutMode,
  RelationProtocol,
  SavedMap,
  CreateSavedMapRequest,
  UpdateSavedMapRequest,
  ServiceRelation,
  ServiceDetails,
  ServiceSource,
  ServiceSummary,
} from '../types/api'

export class ApiError extends Error {
  constructor(
    message: string,
    readonly status: number,
    readonly code?: string,
  ) {
    super(message)
  }
}

async function request<T>(path: string, init?: RequestInit): Promise<T> {
  const response = await fetch(path, {
    ...init,
    headers: {
      Accept: 'application/json',
      ...init?.headers,
    },
  })
  if (!response.ok) {
    const problem = await response.json().catch(() => null)
    throw new ApiError(
      problem?.detail ?? `Запрос завершился с кодом ${response.status}`,
      response.status,
      problem?.code,
    )
  }
  if (response.status === 204) return undefined as T
  return response.json() as Promise<T>
}

export interface GraphRequest {
  root: string
  depth: number
  direction: GraphDirection
  protocols: RelationProtocol[]
  includeUnresolved?: boolean
  includeSelfLoops?: boolean
  search?: string
  layout?: LayoutMode
}

export const api = {
  async importCatalog(file: File, name?: string): Promise<CatalogImportResponse> {
    const body = new FormData()
    body.append('file', file)
    if (name?.trim()) body.append('name', name.trim())
    return request('/api/v1/catalogs', { method: 'POST', body })
  },

  status: (catalogId: string) =>
    request<CatalogStatusResponse>(`/api/v1/catalogs/${catalogId}/status`),

  services: (catalogId: string, query?: string) => {
    const params = new URLSearchParams()
    if (query?.trim()) params.set('query', query.trim())
    const suffix = params.size ? `?${params}` : ''
    return request<ServiceSummary[]>(`/api/v1/catalogs/${catalogId}/services${suffix}`)
  },

  service: (catalogId: string, serviceId: string) =>
    request<ServiceDetails>(`/api/v1/catalogs/${catalogId}/services/${encodeURIComponent(serviceId)}`),

  serviceSource: (catalogId: string, serviceId: string) =>
    request<ServiceSource>(`/api/v1/catalogs/${catalogId}/services/${encodeURIComponent(serviceId)}/source`),

  graph: (catalogId: string, graphRequest: GraphRequest, signal?: AbortSignal) => {
    const params = new URLSearchParams({
      root: graphRequest.root,
      depth: String(graphRequest.depth),
      direction: graphRequest.direction,
      protocols: graphRequest.protocols.join(','),
      includeUnresolved: String(graphRequest.includeUnresolved ?? true),
      includeSelfLoops: String(graphRequest.includeSelfLoops ?? false),
    })
    if (graphRequest.search?.trim()) params.set('search', graphRequest.search.trim())
    return request<GraphResponse>(`/api/v1/catalogs/${catalogId}/graph?${params}`, { signal })
  },

  relation: (catalogId: string, relationId: string) =>
    request<ServiceRelation>(`/api/v1/catalogs/${catalogId}/relations/${relationId}`),

  savedMaps: (catalogId: string, query?: string) => {
    const params = new URLSearchParams()
    if (query?.trim()) params.set('query', query.trim())
    const suffix = params.size ? `?${params}` : ''
    return request<SavedMap[]>(`/api/v1/catalogs/${catalogId}/saved-maps${suffix}`)
  },

  savedMap: (catalogId: string, savedMapId: string) =>
    request<SavedMap>(`/api/v1/catalogs/${catalogId}/saved-maps/${savedMapId}`),

  createSavedMap: (catalogId: string, body: CreateSavedMapRequest) =>
    request<SavedMap>(`/api/v1/catalogs/${catalogId}/saved-maps`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(body),
    }),

  updateSavedMap: (catalogId: string, savedMapId: string, body: UpdateSavedMapRequest) =>
    request<SavedMap>(`/api/v1/catalogs/${catalogId}/saved-maps/${savedMapId}`, {
      method: 'PUT',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(body),
    }),

  copySavedMap: (catalogId: string, savedMapId: string, name?: string) =>
    request<SavedMap>(`/api/v1/catalogs/${catalogId}/saved-maps/${savedMapId}/copies`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ name: name?.trim() || null }),
    }),

  deleteSavedMap: (catalogId: string, savedMapId: string) =>
    request<void>(`/api/v1/catalogs/${catalogId}/saved-maps/${savedMapId}`, { method: 'DELETE' }),
}
