export type CatalogStatus = 'PROCESSING' | 'READY' | 'FAILED'
export type CatalogRole = 'VIEWER' | 'EDITOR' | 'OWNER'
export type GraphDirection = 'OUTGOING' | 'INCOMING' | 'BOTH'
export type RelationProtocol = 'REST' | 'KAFKA' | 'RABBITMQ' | 'MESSAGING' | 'UNKNOWN'
export type RelationConfidence = 'HIGH' | 'MEDIUM' | 'LOW'
export type DiagnosticSeverity = 'INFO' | 'WARNING' | 'ERROR'
export type LayoutMode = 'RADIAL' | 'LAYERED'
export type UserRole = 'ADMIN' | 'USER'
export type SavedMapVisibility = 'PRIVATE' | 'SHARED'
export type SavedMapRole = 'VIEWER' | 'EDITOR' | 'OWNER'
export type SavedMapChangeType = 'CREATED' | 'UPDATED' | 'VISIBILITY_CHANGED' | 'RESTORED' | 'IMPORTED'
export type SavedMapAuditAction = 'CREATED' | 'UPDATED' | 'RESTORED' | 'VISIBILITY_CHANGED' | 'MEMBER_GRANTED' | 'MEMBER_ROLE_CHANGED' | 'MEMBER_REMOVED' | 'DELETED'
export type OpenApiSourceKind = 'COMMON_GATEWAY' | 'INDIVIDUAL_HOST' | 'CUSTOM'
export type OpenApiRoutingGroup = 'PREFIX' | 'DEFAULT'

export interface OpenApiSource {
  id: string
  displayName: string
  kind: OpenApiSourceKind
  urlTemplate: string
  enabled: boolean
}

export interface OpenApiRoutingRule {
  group: OpenApiRoutingGroup
  sourceId: string
  priority: number
}

export interface OpenApiProfileDraft {
  displayName: string
  active: boolean
  prefixMatch: string
  maxParallelRequests: number
  connectTimeoutMs: number
  readTimeoutMs: number
  maxDocumentBytes: number
  maxRetries: number
  allowedHosts: string[]
  sources: OpenApiSource[]
  routing: OpenApiRoutingRule[]
}

export interface OpenApiProfile extends OpenApiProfileDraft {
  id: string
  version: number
  updatedAt: string
}

export interface OpenApiUrlPreview {
  serviceId: string
  matchedRule: OpenApiRoutingGroup
  prefixMatch: string
  urls: Array<{
    order: number
    sourceId: string
    sourceName: string
    sourceKind: OpenApiSourceKind
    url: string
  }>
}

export interface OpenApiProbeResult {
  sourceId: string
  sourceName: string
  url: string
  status: string
  httpStatus: number | null
  specificationVersion: string | null
  operationCount: number | null
  schemaCount: number | null
  durationMs: number
  error: string | null
}

export interface OpenApiProbe {
  serviceId: string
  results: OpenApiProbeResult[]
}

export type OpenApiCollectionStatus = 'QUEUED' | 'RUNNING' | 'COMPLETED' | 'COMPLETED_WITH_ERRORS' | 'CANCEL_REQUESTED' | 'CANCELLED' | 'FAILED'
export type OpenApiServiceResultStatus = 'QUEUED' | 'RUNNING' | 'SUCCESS' | 'NOT_FOUND' | 'AUTH_ERROR' | 'UNAVAILABLE' | 'INVALID_DOCUMENT' | 'CANCELLED' | 'FAILED'

export interface OpenApiCollection {
  id: string
  catalogId: string
  catalogRevisionId: string
  number: number
  status: OpenApiCollectionStatus
  trigger: 'CATALOG_IMPORT' | 'MANUAL' | 'RETRY_ERRORS'
  requestedByName: string
  profileName: string
  profileVersion: number
  counts: { total: number; processed: number; success: number; missing: number; authError: number; unavailable: number; invalid: number }
  createdAt: string
  startedAt: string | null
  finishedAt: string | null
  failureDetail: string | null
}

export interface OpenApiFetchAttempt {
  sourceId: string
  sourceKind: OpenApiSourceKind
  url: string
  status: string
  httpStatus: number | null
  durationMs: number
  errorCode: string | null
  errorDetail: string | null
}

export interface OpenApiServiceResult {
  serviceId: string
  status: OpenApiServiceResultStatus
  attempts: OpenApiFetchAttempt[]
  usedSourceId: string | null
  usedSourceKind: OpenApiSourceKind | null
  documentHash: string | null
  errorCode: string | null
  errorDetail: string | null
  operationCount: number
  schemaCount: number
  startedAt: string | null
  finishedAt: string | null
  documentReceivedAt: string | null
}

export interface OpenApiCollectionDetails {
  collection: OpenApiCollection
  services: OpenApiServiceResult[]
}

export type OpenApiRelationMatchStatus = 'MATCHED' | 'AMBIGUOUS_HTTP_METHOD' | 'PATH_NOT_FOUND' | 'DOCUMENT_UNAVAILABLE' | 'MANUALLY_RESOLVED'

export interface OpenApiOperationSummary {
  id: string
  method: string
  path: string
  operationId: string | null
  summary: string | null
  deprecated: boolean
}

export interface OpenApiOperationContract {
  operation: OpenApiOperationSummary
  description: string | null
  parameters: unknown
  requestBodies: Array<{ contentType: string; schema: unknown }>
  responseBodies: Array<{ statusCode: string; contentType: string; schema: unknown }>
}

export interface OpenApiRestContract {
  restDetailKey: string
  targetServiceId: string
  rawPath: string
  normalizedPath: string
  status: OpenApiRelationMatchStatus
  candidates: OpenApiOperationSummary[]
  selectedOperation: OpenApiOperationContract | null
  manuallyResolved: boolean
}

export interface OpenApiRelationContract {
  available: boolean
  message: string | null
  collectionId: string | null
  collectionNumber: number | null
  catalogRevisionId: string
  relationId: string
  restCalls: OpenApiRestContract[]
}

export interface LocalUser {
  id: string
  username: string
  displayName: string
  role: UserRole
  enabled: boolean
  createdAt: string
  updatedAt: string
}

export interface AuthSession {
  authenticated: boolean
  setupRequired: boolean
  user: LocalUser | null
}

export interface ImportSummary {
  services: number
  yamlFiles: number
  restIntegrations: number
  messageBindings: number
  relations: number
  warnings: number
  errors: number
}

export interface CatalogImportResponse {
  catalogId: string
  status: CatalogStatus
  revisionId: string | null
}

export interface CatalogStatusResponse {
  catalogId: string
  name: string | null
  status: CatalogStatus
  progress: number
  summary: ImportSummary | null
  failureCode: string | null
  failureDetail: string | null
  createdAt: string
  updatedAt: string
  currentRevisionId: string | null
  currentRevisionNumber: number
  role: CatalogRole
}

export interface CatalogSummary {
  catalogId: string
  name: string | null
  status: CatalogStatus
  summary: ImportSummary | null
  currentRevisionNumber: number
  updatedAt: string
  role: CatalogRole
}

export interface CatalogMember {
  userId: string
  username: string
  displayName: string
  role: CatalogRole
  createdAt: string
  updatedAt: string
}

export interface UserCatalogAccess {
  catalogId: string
  name: string | null
  role: CatalogRole | null
  inherited: boolean
}

export interface CatalogRevision {
  id: string
  catalogId: string
  number: number
  sourceHash: string
  createdAt: string
  summary: ImportSummary
  active: boolean
}

export interface RevisionChangeSet {
  added: string[]
  removed: string[]
  changed: string[]
}

export interface CatalogRevisionComparison {
  fromRevision: CatalogRevision
  toRevision: CatalogRevision
  services: RevisionChangeSet
  relations: RevisionChangeSet
  integrationChanges: IntegrationChange[]
  integrationSummary: IntegrationChangeSummary
  fromParserCoverage: ParserCoverage
  toParserCoverage: ParserCoverage
  technicalObligations: TechnicalObligation[]
  openApiDiff: OpenApiRevisionDiff
}

export type IntegrationChangeStatus = 'ADDED' | 'REMOVED' | 'MODIFIED' | 'UNCHANGED'

export interface EndpointSnapshot {
  propertyName: string
  rawValue: string
  resolvedValue: string | null
  source: SourceRef
}

export interface IntegrationSnapshot {
  stableIdentity: string
  relationId: string
  sourceServiceId: string
  targetServiceId: string
  externalTarget: boolean
  protocol: RelationProtocol
  confidence: RelationConfidence
  integrationKey: string | null
  baseUrlRaw: string | null
  endpointTemplates: EndpointSnapshot[]
  resolutionStrategy: string | null
  destination: string | null
  producerBinding: string | null
  consumerBinding: string | null
  producerGroup: string | null
  consumerGroup: string | null
  producerBinder: string | null
  consumerBinder: string | null
  evidence: SourceRef[]
  diagnostics: Diagnostic[]
  identityAmbiguous: boolean
}

export interface FieldChange {
  field: string
  valueType: 'STRING' | 'STRING_LIST' | 'ENUM' | 'BOOLEAN' | 'EVIDENCE' | 'DIAGNOSTICS'
  beforeValue: unknown
  afterValue: unknown
}

export interface IntegrationChange {
  stableIdentity: string
  status: IntegrationChangeStatus
  protocol: RelationProtocol
  before: IntegrationSnapshot | null
  after: IntegrationSnapshot | null
  fieldChanges: FieldChange[]
}

export interface IntegrationChangeSummary {
  added: number
  removed: number
  modified: number
  unchanged: number
  ambiguous: number
}

export interface ParserCoverage {
  configFiles: number
  recognizedServices: number
  recognizedRestIntegrations: number
  recognizedMessageBindings: number
  ignoredConfigFiles: number
  malformedYamlFiles: number
  unresolvedItems: number
  ambiguousItems: number
  diagnosticsByCode: Record<string, number>
  files: ParserFileCoverage[]
}

export type ParserFileStatus = 'SELECTED' | 'PROCESSED' | 'IGNORED' | 'MALFORMED' | 'UNSUPPORTED'

export interface ParserFileCoverage {
  relativePath: string
  status: ParserFileStatus
  reason: string
  selectedForService: boolean
  serviceId: string | null
  diagnostics: Diagnostic[]
  restIntegrations: number
  messageBindings: number
  confidence: RelationConfidence | null
}

export interface TechnicalObligation {
  id: string
  severity: 'INFO' | 'WARNING' | 'CRITICAL'
  title: string
  rationale: string
  integrationIdentity: string
  status: 'OPEN'
}

export type CoverageStatus = 'UNASSESSED' | 'MANUAL' | 'AUTOMATED' | 'NOT_APPLICABLE'

export interface ManualCoverage {
  id: string
  catalogId: string
  fromRevisionId: string
  toRevisionId: string
  integrationIdentity: string
  status: CoverageStatus
  reference: string | null
  note: string | null
  assessedById: string | null
  assessedByName: string
  assessedAt: string
  version: number
}

export interface ManualCoverageHistoryEntry {
  previous: ManualCoverage | null
  current: ManualCoverage
}

export type ContractCompatibility = 'BREAKING' | 'COMPATIBLE' | 'UNKNOWN'

export interface ContractFieldChange {
  pointer: string
  beforeValue: unknown
  afterValue: unknown
  breaking: boolean
  compatibility: ContractCompatibility
  classificationReason: string | null
}

export interface ContractElementChange {
  elementType: 'OPERATION' | 'SCHEMA'
  key: string
  status: IntegrationChangeStatus
  breaking: boolean
  compatibility: ContractCompatibility
  classificationReason: string | null
  fieldChanges: ContractFieldChange[]
}

export interface OpenApiRevisionDiff {
  available: boolean
  message: string | null
  fromCollectionId: string | null
  toCollectionId: string | null
  services: Array<{
    serviceId: string
    beforeDocument: { hash: string; specificationVersion: string; originalContentType: string | null; compressedSizeBytes: number; uncompressedSizeBytes: number } | null
    afterDocument: { hash: string; specificationVersion: string; originalContentType: string | null; compressedSizeBytes: number; uncompressedSizeBytes: number } | null
    changes: ContractElementChange[]
  }>
  summary: { servicesCompared: number; elementsAdded: number; elementsRemoved: number; elementsModified: number; breakingChanges: number; compatibleChanges: number; unknownChanges: number }
}

export interface Diagnostic {
  code: string
  severity: DiagnosticSeverity
  message: string
  serviceId: string | null
  source: {
    relativeFilePath: string
    yamlPath: string
  } | null
  context: Record<string, unknown>
}

export interface DiagnosticCounts {
  warning: number
  error: number
}

export interface ServiceSummary {
  id: string
  displayName: string
  resolved: boolean
  declaredName: string | null
  directoryName: string | null
  sourceFile: string | null
  diagnosticCounts: DiagnosticCounts
}

export interface SourceRef {
  serviceId: string
  relativeFilePath: string
  yamlPath: string
  line?: number | null
  column?: number | null
  extractor?: string | null
}

export interface RawRestIntegration {
  ownerServiceId: string
  integrationKey: string
  baseUrlRaw: string
}

export interface RawMessageBinding {
  ownerServiceId: string
  bindingName: string
  destination: string
  direction: string
  binderName: string | null
  brokerType: string
  group: string | null
}

export interface ServiceDetails {
  service: ServiceSummary
  aliases: string[]
  restIntegrations: RawRestIntegration[]
  messageBindings: RawMessageBinding[]
  incomingRelations: ServiceRelation[]
  outgoingRelations: ServiceRelation[]
  diagnostics: Diagnostic[]
}

export interface ServiceSource {
  serviceId: string
  relativeFilePath: string
  language: 'yaml'
  content: string
  sizeBytes: number
  lineCount: number
  redacted: boolean
}

export interface GraphNode {
  id: string
  displayName: string
  level: number
  resolved: boolean
  declaredName: string | null
  directoryName: string | null
  diagnosticCounts: DiagnosticCounts
}

export interface GraphEdge {
  id: string
  source: string
  target: string
  protocols: RelationProtocol[]
  confidence: RelationConfidence
  summary: {
    restIntegrationCount: number
    destinationCount: number
  }
}

export interface GraphResponse {
  catalogId: string
  rootServiceId: string
  query: {
    depth: number
    direction: GraphDirection
    protocols: RelationProtocol[]
    includeUnresolved: boolean
    includeSelfLoops: boolean
  }
  nodes: GraphNode[]
  edges: GraphEdge[]
  warnings: Diagnostic[]
}

export interface RestRelationDetail {
  integrationKey: string
  baseUrlRaw: string
  endpointTemplates: Array<{ propertyName: string; rawValue: string }>
  confidence: number
  source: SourceRef
}

export interface MessagingRelationDetail {
  destination: string
  producerBinding: string | null
  consumerBinding: string | null
  brokerType: string
  producerSource: SourceRef | null
  consumerSource: SourceRef | null
  producerGroup: string | null
  consumerGroup: string | null
  producerBinder: string | null
  consumerBinder: string | null
}

export interface ServiceRelation {
  id: string
  sourceServiceId: string
  targetServiceId: string
  protocols: RelationProtocol[]
  restDetails: RestRelationDetail[]
  messagingDetails: MessagingRelationDetail[]
  confidence: RelationConfidence
  diagnostics: Diagnostic[]
}

export interface SavedMapViewport {
  x: number
  y: number
  zoom: number
}

export interface SavedMapState {
  schemaVersion: 1
  rootServiceIds: string[]
  depth: number
  expandedServiceIds: string[]
  hiddenServiceIds: string[]
  protocols: RelationProtocol[]
  direction: GraphDirection
  layout: LayoutMode
  viewport: SavedMapViewport
  selectedElement: string | null
}

export interface SavedMap {
  id: string
  catalogId: string
  catalogRevisionId: string
  name: string
  description: string | null
  state: SavedMapState
  nodeCount: number
  edgeCount: number
  version: number
  visibility: SavedMapVisibility
  currentUserRole: SavedMapRole
  ownerId: string | null
  ownerName: string | null
  createdById: string | null
  createdByName: string | null
  updatedById: string | null
  updatedByName: string | null
  createdAt: string
  updatedAt: string
}

export interface CreateSavedMapRequest {
  name: string
  description?: string | null
  catalogRevisionId?: string | null
  visibility?: SavedMapVisibility
  state: SavedMapState
}

export interface UpdateSavedMapRequest extends CreateSavedMapRequest {
  version: number
}

export interface SavedMapMigrationPreview {
  sourceRevisionId: string
  targetRevisionId: string
  canMigrate: boolean
  missingRootServiceIds: string[]
  removedExpandedServiceIds: string[]
  removedHiddenServiceIds: string[]
  migratedState: SavedMapState | null
  nodeCount: number | null
  edgeCount: number | null
}

export interface SavedMapMember {
  userId: string
  username: string
  displayName: string
  role: SavedMapRole
  createdAt: string
  updatedAt: string
}

export interface SavedMapVersion {
  version: number
  catalogRevisionId: string | null
  name: string
  description: string | null
  state: SavedMapState
  nodeCount: number
  edgeCount: number
  visibility: SavedMapVisibility
  changeType: SavedMapChangeType
  changeSummary: string
  actorId: string | null
  actorName: string
  createdAt: string
}

export interface SavedMapAuditEvent {
  id: string
  action: SavedMapAuditAction
  mapVersion: number | null
  actorId: string | null
  actorName: string
  details: Record<string, string>
  createdAt: string
}

export interface UserNotification {
  id: string
  catalogId: string
  savedMapId: string
  type: string
  title: string
  message: string
  readAt: string | null
  createdAt: string
}

export interface NotificationInbox {
  items: UserNotification[]
  unreadCount: number
}
