import type {
  CatalogImportResponse,
  CatalogStatusResponse,
  CatalogSummary,
  CatalogMember,
  CatalogRole,
  CatalogRevision,
  CatalogRevisionComparison,
  GraphDirection,
  GraphResponse,
  LayoutMode,
  RelationProtocol,
  SavedMap,
  SavedMapMigrationPreview,
  CreateSavedMapRequest,
  UpdateSavedMapRequest,
  SavedMapMember,
  SavedMapRole,
  SavedMapVisibility,
  ServiceRelation,
  ServiceDetails,
  ServiceSource,
  ServiceSummary,
  AuthSession,
  LocalUser,
  UserRole,
  SavedMapVersion,
  SavedMapAuditEvent,
  NotificationInbox,
  UserCatalogAccess,
  OpenApiProfile,
  OpenApiProfileDraft,
  OpenApiUrlPreview,
  OpenApiProbe,
  OpenApiCollection,
  OpenApiCollectionDetails,
  OpenApiRelationContract,
  ManualCoverage,
  CoverageStatus,
  ManualCoverageHistoryEntry,
} from '../types/api'

export class ApiError extends Error {
  constructor(
    message: string,
    readonly status: number,
    readonly code?: string,
    readonly details?: Record<string, unknown>,
  ) {
    super(message)
  }
}

async function request<T>(path: string, init?: RequestInit): Promise<T> {
  const method = (init?.method ?? 'GET').toUpperCase()
  const csrf = !['GET', 'HEAD', 'OPTIONS'].includes(method) ? readCookie('XSRF-TOKEN') : undefined
  const response = await fetch(path, {
    ...init,
    credentials: 'same-origin',
    headers: {
      Accept: 'application/json',
      ...(csrf ? { 'X-XSRF-TOKEN': csrf } : {}),
      ...init?.headers,
    },
  })
  if (!response.ok) {
    const problem = await response.json().catch(() => null)
    if (response.status === 401 && !path.endsWith('/auth/login')) {
      window.dispatchEvent(new Event('service-map-auth-expired'))
    }
    throw new ApiError(
      problem?.detail ?? `Запрос завершился с кодом ${response.status}`,
      response.status,
      problem?.code,
      problem ?? undefined,
    )
  }
  if (response.status === 204) return undefined as T
  return response.json() as Promise<T>
}

function readCookie(name: string): string | undefined {
  const prefix = `${name}=`
  const value = document.cookie.split(';').map((item) => item.trim())
    .find((value) => value.startsWith(prefix))
    ?.slice(prefix.length)
  return value ? decodeURIComponent(value) : undefined
}

async function download(path: string): Promise<{ blob: Blob; fileName: string }> {
  const response = await fetch(path, { credentials: 'same-origin' })
  if (!response.ok) {
    const problem = await response.json().catch(() => null)
    throw new ApiError(problem?.detail ?? 'Запрос завершился с кодом ' + response.status, response.status, problem?.code)
  }
  const disposition = response.headers.get('Content-Disposition') ?? ''
  const fileName = disposition.match(/filename="?([^";]+)"?/i)?.[1] ?? 'integration-change-review'
  return { blob: await response.blob(), fileName }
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
  revisionId?: string
}

export const api = {
  authSession: () => request<AuthSession>('/api/v1/auth/session'),

  setupLocalAccount: (body: { username: string; displayName: string; password: string }) =>
    request<AuthSession>('/api/v1/auth/setup', {
      method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(body),
    }),

  login: (body: { username: string; password: string }) => request<AuthSession>('/api/v1/auth/login', {
    method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(body),
  }),

  logout: () => request<void>('/api/v1/auth/logout', { method: 'POST' }),

  users: () => request<LocalUser[]>('/api/v1/users'),

  createUser: (body: { username: string; displayName: string; password: string; role: UserRole }) =>
    request<LocalUser>('/api/v1/users', {
      method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(body),
    }),

  updateUser: (userId: string, body: { username: string; displayName: string; role: UserRole; enabled: boolean; password?: string }) =>
    request<LocalUser>(`/api/v1/users/${encodeURIComponent(userId)}`, {
      method: 'PUT', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(body),
    }),

  deleteUser: (userId: string) =>
    request<void>(`/api/v1/users/${encodeURIComponent(userId)}`, { method: 'DELETE' }),

  userCatalogAccess: (userId: string) =>
    request<UserCatalogAccess[]>(`/api/v1/users/${encodeURIComponent(userId)}/catalog-access`),

  openApiProfile: () => request<OpenApiProfile>('/api/v1/admin/openapi/profile'),

  updateOpenApiProfile: (expectedVersion: number, profile: OpenApiProfileDraft) =>
    request<OpenApiProfile>('/api/v1/admin/openapi/profile', {
      method: 'PUT', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ expectedVersion, profile }),
    }),

  previewOpenApiProfile: (serviceId: string, profile?: OpenApiProfileDraft) =>
    request<OpenApiUrlPreview>('/api/v1/admin/openapi/preview', {
      method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ serviceId, profile }),
    }),

  probeOpenApiProfile: (serviceId: string, profile?: OpenApiProfileDraft) =>
    request<OpenApiProbe>('/api/v1/admin/openapi/probe', {
      method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ serviceId, profile }),
    }),

  openApiCollections: (catalogId?: string, revisionId?: string) => {
    const params = new URLSearchParams()
    if (catalogId) params.set('catalogId', catalogId)
    if (revisionId) params.set('revisionId', revisionId)
    return request<OpenApiCollection[]>(`/api/v1/admin/openapi/collections${params.size ? `?${params}` : ''}`)
  },

  openApiCollection: (collectionId: string) =>
    request<OpenApiCollectionDetails>(`/api/v1/admin/openapi/collections/${encodeURIComponent(collectionId)}`),

  startOpenApiCollection: (catalogId: string, revisionId?: string) => {
    const params = new URLSearchParams({ catalogId })
    if (revisionId) params.set('revisionId', revisionId)
    return request<OpenApiCollection>(`/api/v1/admin/openapi/collections?${params}`, { method: 'POST' })
  },

  retryOpenApiCollectionErrors: (collectionId: string) =>
    request<OpenApiCollection>(`/api/v1/admin/openapi/collections/${encodeURIComponent(collectionId)}/retry-errors`, { method: 'POST' }),

  cancelOpenApiCollection: (collectionId: string) =>
    request<void>(`/api/v1/admin/openapi/collections/${encodeURIComponent(collectionId)}/cancel`, { method: 'POST' }),

  catalogs: () => request<CatalogSummary[]>('/api/v1/catalogs'),

  async importCatalog(file: File, name?: string): Promise<CatalogImportResponse> {
    const body = new FormData()
    body.append('file', file)
    if (name?.trim()) body.append('name', name.trim())
    return request('/api/v1/catalogs', { method: 'POST', body })
  },

  status: (catalogId: string) =>
    request<CatalogStatusResponse>(`/api/v1/catalogs/${catalogId}/status`),

  catalogMembers: (catalogId: string) =>
    request<CatalogMember[]>(`/api/v1/catalogs/${catalogId}/members`),

  catalogMemberCandidates: (catalogId: string) =>
    request<LocalUser[]>(`/api/v1/catalogs/${catalogId}/members/candidates`),

  setCatalogMember: (catalogId: string, body: { username: string; role: CatalogRole }) =>
    request<CatalogMember>(`/api/v1/catalogs/${catalogId}/members`, {
      method: 'PUT', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(body),
    }),

  removeCatalogMember: (catalogId: string, userId: string) =>
    request<void>(`/api/v1/catalogs/${catalogId}/members/${encodeURIComponent(userId)}`, { method: 'DELETE' }),

  revisions: (catalogId: string) =>
    request<CatalogRevision[]>(`/api/v1/catalogs/${catalogId}/revisions`),

  async importRevision(catalogId: string, file: File): Promise<CatalogRevision> {
    const body = new FormData()
    body.append('file', file)
    return request(`/api/v1/catalogs/${catalogId}/revisions`, { method: 'POST', body })
  },

  compareRevisions: (catalogId: string, from: string, to: string) => {
    const params = new URLSearchParams({ from, to })
    return request<CatalogRevisionComparison>(`/api/v1/catalogs/${catalogId}/revisions/compare?${params}`)
  },

  revisionCoverage: (catalogId: string, from: string, to: string) => {
    const params = new URLSearchParams({ from, to })
    return request<ManualCoverage[]>(`/api/v1/catalogs/${catalogId}/revisions/compare/coverage?${params}`)
  },

  revisionCoverageHistory: (catalogId: string, coverageId: string) =>
    request<ManualCoverageHistoryEntry[]>('/api/v1/catalogs/' + catalogId + '/revisions/compare/coverage/' + encodeURIComponent(coverageId) + '/history'),

  downloadRevisionReview: (catalogId: string, from: string, to: string, format: 'markdown' | 'html' | 'json') => {
    const params = new URLSearchParams({ from, to, format })
    return download('/api/v1/catalogs/' + catalogId + '/revisions/compare/export?' + params)
  },

  updateRevisionCoverage: (catalogId: string, from: string, to: string, body: { integrationIdentity: string; status: CoverageStatus; reference?: string; note?: string }) => {
    const params = new URLSearchParams({ from, to })
    return request<ManualCoverage>(`/api/v1/catalogs/${catalogId}/revisions/compare/coverage?${params}`, {
      method: 'PUT', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(body),
    })
  },

  uploadRevisionOpenApiSnapshot: (catalogId: string, revisionId: string, serviceId: string, file: File) => {
    const body = new FormData(); body.append('file', file)
    const params = new URLSearchParams({ serviceId })
    return request<OpenApiCollection>(`/api/v1/catalogs/${catalogId}/revisions/${revisionId}/openapi-snapshots?${params}`, { method: 'POST', body })
  },

  services: (catalogId: string, query?: string, revisionId?: string) => {
    const params = new URLSearchParams()
    if (query?.trim()) params.set('query', query.trim())
    if (revisionId) params.set('revisionId', revisionId)
    const suffix = params.size ? `?${params}` : ''
    return request<ServiceSummary[]>(`/api/v1/catalogs/${catalogId}/services${suffix}`)
  },

  service: (catalogId: string, serviceId: string, revisionId?: string) => {
    const suffix = revisionId ? `?revisionId=${encodeURIComponent(revisionId)}` : ''
    return request<ServiceDetails>(`/api/v1/catalogs/${catalogId}/services/${encodeURIComponent(serviceId)}${suffix}`)
  },

  serviceSource: (catalogId: string, serviceId: string, revisionId?: string) => {
    const suffix = revisionId ? `?revisionId=${encodeURIComponent(revisionId)}` : ''
    return request<ServiceSource>(`/api/v1/catalogs/${catalogId}/services/${encodeURIComponent(serviceId)}/source${suffix}`)
  },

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
    if (graphRequest.revisionId) params.set('revisionId', graphRequest.revisionId)
    return request<GraphResponse>(`/api/v1/catalogs/${catalogId}/graph?${params}`, { signal })
  },

  relation: (catalogId: string, relationId: string, revisionId?: string) => {
    const suffix = revisionId ? `?revisionId=${encodeURIComponent(revisionId)}` : ''
    return request<ServiceRelation>(`/api/v1/catalogs/${catalogId}/relations/${relationId}${suffix}`)
  },

  relationOpenApiContract: (catalogId: string, relationId: string, revisionId?: string, collectionId?: string) => {
    const params = new URLSearchParams()
    if (revisionId) params.set('revisionId', revisionId)
    if (collectionId) params.set('collectionId', collectionId)
    return request<OpenApiRelationContract>(`/api/v1/catalogs/${catalogId}/relations/${relationId}/openapi-contract${params.size ? `?${params}` : ''}`)
  },

  overrideRelationOpenApiOperation: (catalogId: string, relationId: string, collectionId: string, restDetailKey: string, operationId: string, revisionId?: string) => {
    const params = new URLSearchParams({ collectionId })
    if (revisionId) params.set('revisionId', revisionId)
    return request<OpenApiRelationContract>(`/api/v1/catalogs/${catalogId}/relations/${relationId}/openapi-contract/override?${params}`, {
      method: 'PUT', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ restDetailKey, operationId }),
    })
  },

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

  savedMapMembers: (catalogId: string, savedMapId: string) =>
    request<SavedMapMember[]>(`/api/v1/catalogs/${catalogId}/saved-maps/${savedMapId}/members`),

  savedMapMemberCandidates: (catalogId: string, savedMapId: string) =>
    request<LocalUser[]>(`/api/v1/catalogs/${catalogId}/saved-maps/${savedMapId}/members/candidates`),

  setSavedMapMember: (catalogId: string, savedMapId: string, body: { username: string; role: SavedMapRole }) =>
    request<SavedMapMember>(`/api/v1/catalogs/${catalogId}/saved-maps/${savedMapId}/members`, {
      method: 'PUT', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(body),
    }),

  removeSavedMapMember: (catalogId: string, savedMapId: string, userId: string) =>
    request<void>(`/api/v1/catalogs/${catalogId}/saved-maps/${savedMapId}/members/${encodeURIComponent(userId)}`, { method: 'DELETE' }),

  setSavedMapVisibility: (catalogId: string, savedMapId: string, visibility: SavedMapVisibility, version: number) =>
    request<SavedMap>(`/api/v1/catalogs/${catalogId}/saved-maps/${savedMapId}/visibility`, {
      method: 'PUT', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ visibility, version }),
    }),

  savedMapHistory: (catalogId: string, savedMapId: string) =>
    request<SavedMapVersion[]>(`/api/v1/catalogs/${catalogId}/saved-maps/${savedMapId}/history`),

  savedMapActivity: (catalogId: string, savedMapId: string) =>
    request<SavedMapAuditEvent[]>(`/api/v1/catalogs/${catalogId}/saved-maps/${savedMapId}/activity`),

  restoreSavedMap: (catalogId: string, savedMapId: string, sourceVersion: number, expectedVersion: number) =>
    request<SavedMap>(`/api/v1/catalogs/${catalogId}/saved-maps/${savedMapId}/restore`, {
      method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ sourceVersion, expectedVersion }),
    }),

  notifications: (unreadOnly = false) =>
    request<NotificationInbox>(`/api/v1/notifications?unreadOnly=${unreadOnly}`),

  markNotificationRead: (notificationId: string) =>
    request<void>(`/api/v1/notifications/${encodeURIComponent(notificationId)}/read`, { method: 'POST' }),

  markAllNotificationsRead: () => request<void>('/api/v1/notifications/read-all', { method: 'POST' }),

  previewSavedMapMigration: (catalogId: string, savedMapId: string, targetRevisionId?: string) =>
    request<SavedMapMigrationPreview>(`/api/v1/catalogs/${catalogId}/saved-maps/${savedMapId}/migration-preview`, {
      method: 'POST', headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ targetRevisionId: targetRevisionId ?? null }),
    }),

  migrateSavedMapCopy: (catalogId: string, savedMapId: string, targetRevisionId?: string, name?: string) =>
    request<SavedMap>(`/api/v1/catalogs/${catalogId}/saved-maps/${savedMapId}/migration-copies`, {
      method: 'POST', headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ targetRevisionId: targetRevisionId ?? null, name: name?.trim() || null }),
    }),
}
