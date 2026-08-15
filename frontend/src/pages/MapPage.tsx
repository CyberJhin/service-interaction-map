import { useQuery, useQueryClient } from '@tanstack/react-query'
import {
  Background,
  BackgroundVariant,
  Controls,
  getViewportForBounds,
  MarkerType,
  MiniMap,
  ReactFlow,
  type ReactFlowInstance,
} from '@xyflow/react'
import {
  CheckCircle2,
  CircleAlert,
  Download,
  Info,
  LoaderCircle,
  Save,
  X,
} from 'lucide-react'
import { useCallback, useEffect, useMemo, useRef, useState } from 'react'
import {
  type BlockerFunction,
  useBlocker,
  useParams,
  useSearchParams,
} from 'react-router-dom'
import { AppShell } from '../components/AppShell'
import { DetailsPanel } from '../components/DetailsPanel'
import { ExportDialog } from '../components/ExportDialog'
import { SaveMapDialog } from '../components/SaveMapDialog'
import { MapToolbar } from '../components/MapToolbar'
import {
  ProtocolEdge,
  type ProtocolFlowEdge,
} from '../components/ProtocolEdge'
import {
  ServiceNode,
  type ServiceFlowNode,
} from '../components/ServiceNode'
import { api, ApiError } from '../lib/api'
import { calculateEdgeRouteOffsets } from '../lib/edgeRouting'
import { denseVisualEdgeIds, groupGraphEdges } from '../lib/edgeGroups'
import {
  analyzeExplorationGraph,
  parseExpandedServiceIds,
  type ExpansionContributionStatus,
} from '../lib/explorationGraph'
import { serviceNodeDimensions } from '../lib/nodeDimensions'
import { symmetricGraphBounds } from '../lib/mapViewport'
import { relationStrokeColor } from '../lib/protocolColors'
import { LEGACY_VIEWPORT, savedMapStatesEqual } from '../lib/savedMapState'
import { useGraphLayout } from '../hooks/useGraphLayout'
import { useUiStore } from '../state/ui'
import type {
  GraphDirection,
  GraphResponse,
  LayoutMode,
  RelationProtocol,
  SavedMapState,
  SavedMapVisibility,
} from '../types/api'

const nodeTypes = { service: ServiceNode }
const edgeTypes = { protocol: ProtocolEdge }
const defaultProtocols: RelationProtocol[] = ['REST', 'KAFKA', 'RABBITMQ', 'MESSAGING']
type HoverTarget =
  | { kind: 'node'; id: string }
  | { kind: 'edge'; id: string }
  | null
interface PendingGraphAction {
  action: 'expand' | 'collapse'
  serviceId: string
  displayName: string
  scope: string
  visibleNodeIds: Set<string>
  visibleEdgeIds: Set<string>
}
interface GraphLoadFailure {
  serviceId: string
  error: Error
}
interface GraphLoadResult {
  responses: GraphResponse[]
  failures: GraphLoadFailure[]
}
interface MapNoticeState {
  type: 'progress' | 'success' | 'info' | 'error'
  title: string
  message?: string
}

export function MapPage() {
  const { catalogId = '' } = useParams()
  const queryClient = useQueryClient()
  const [params, setParams] = useSearchParams()
  const [flow, setFlow] = useState<ReactFlowInstance<ServiceFlowNode, ProtocolFlowEdge> | null>(null)
  const [exportOpen, setExportOpen] = useState(false)
  const [pendingActions, setPendingActions] = useState<Record<string, PendingGraphAction>>({})
  const [exhaustedServiceIds, setExhaustedServiceIds] = useState<Set<string>>(new Set())
  const [optimisticExpandedParam, setOptimisticExpandedParam] = useState<string | null>(null)
  const [fitRequest, setFitRequest] = useState(0)
  const [notice, setNotice] = useState<MapNoticeState | null>(null)
  const [saveDialogMode, setSaveDialogMode] = useState<'new' | 'copy' | null>(null)
  const [savePending, setSavePending] = useState(false)
  const [saveError, setSaveError] = useState('')
  const [versionConflict, setVersionConflict] = useState<number | null>(null)
  const [savedBaseline, setSavedBaseline] = useState<SavedMapState | null>(null)
  const mapCaptureRef = useRef<HTMLDivElement>(null)
  const hoverTargetRef = useRef<HoverTarget>(null)
  const pendingFocusNodeRef = useRef<string | null>(null)
  const fittedScopeRef = useRef('')
  const restoredSavedMapRef = useRef('')
  const pendingSelectedElementRef = useRef<string | null>(null)
  const focusedRelationRef = useRef<string | null>(null)
  const lastGoodGraphRef = useRef<{ root: string; graph: GraphResponse } | null>(null)
  const selectedNodeId = useUiStore((state) => state.selectedNodeId)
  const selectedEdgeId = useUiStore((state) => state.selectedEdgeId)
  const selectNode = useUiStore((state) => state.selectNode)
  const selectEdge = useUiStore((state) => state.selectEdge)
  const clearSelection = useUiStore((state) => state.clearSelection)
  const minimapVisible = useUiStore((state) => state.minimapVisible)

  const root = params.get('root') ?? ''
  const savedMapId = params.get('savedMap') ?? ''
  const requestedRevisionId = params.get('revisionId') || undefined
  const focusRelationId = params.get('focusRelation') || undefined
  const depth = clamp(Number(params.get('depth') ?? 1), 1, 5)
  const direction = parseDirection(params.get('direction'))
  const protocols = parseProtocols(params.get('protocols'))
  const protocolsKey = protocols.join(',')
  const layout = parseLayout(params.get('layout'))
  const hiddenParam = params.get('hidden') ?? ''
  const expandedParam = params.get('expanded') ?? ''
  const currentExpandedParam = optimisticExpandedParam ?? expandedParam
  const explorationScope = [
    catalogId,
    root,
    depth,
    direction,
    protocolsKey,
    hiddenParam,
  ].join('|')
  const requestedExpandedNodeIds = useMemo(
    () => parseExpandedServiceIds(currentExpandedParam, root),
    [currentExpandedParam, root],
  )
  const hiddenNodeIds = useMemo(() => new Set(
    hiddenParam.split(',').map((value) => value.trim()).filter(Boolean),
  ), [hiddenParam])
  const updateParams = useCallback((values: Record<string, string>, replace = false) => {
    setParams((current) => {
      const next = new URLSearchParams(current)
      Object.entries(values).forEach(([key, value]) => value ? next.set(key, value) : next.delete(key))
      return next
    }, { replace })
  }, [setParams])

  const savedMapQuery = useQuery({
    queryKey: ['saved-map', catalogId, savedMapId],
    queryFn: () => api.savedMap(catalogId, savedMapId),
    enabled: Boolean(catalogId && savedMapId),
  })
  const revisionId = savedMapId ? savedMapQuery.data?.catalogRevisionId : requestedRevisionId
  const revisionReady = !savedMapId || Boolean(revisionId)
  const servicesQuery = useQuery({
    queryKey: ['services', catalogId, revisionId],
    queryFn: () => api.services(catalogId, undefined, revisionId),
    enabled: Boolean(catalogId && revisionReady),
  })

  useEffect(() => {
    const savedMap = savedMapQuery.data
    if (!savedMap) return
    const restoreKey = `${savedMap.id}|${savedMap.version}`
    if (restoredSavedMapRef.current === restoreKey) return
    restoredSavedMapRef.current = restoreKey
    pendingSelectedElementRef.current = savedMap.state.selectedElement
    setSavedBaseline(savedMap.state)
    setOptimisticExpandedParam(savedMap.state.expandedServiceIds.join(','))
    clearSelection()
    setParams({
      savedMap: savedMap.id,
      root: savedMap.state.rootServiceIds[0] ?? '',
      depth: String(savedMap.state.depth),
      direction: savedMap.state.direction,
      protocols: savedMap.state.protocols.join(','),
      layout: savedMap.state.layout,
      expanded: savedMap.state.expandedServiceIds.join(','),
      hidden: savedMap.state.hiddenServiceIds.join(','),
    }, { replace: true })
  }, [clearSelection, savedMapQuery.data, setParams])

  useEffect(() => {
    if (params.has('search')) updateParams({ search: '' }, true)
  }, [params, updateParams])

  useEffect(() => {
    if (!savedMapId && !root && servicesQuery.data?.length) {
      updateParams({ root: servicesQuery.data.find((service) => service.resolved)?.id ?? '' }, true)
    }
  }, [root, savedMapId, servicesQuery.data, updateParams])

  const expandedNodeIds = useMemo(() => {
    if (depth !== 1 || !servicesQuery.data) return []
    const expandableIds = new Set(
      servicesQuery.data.filter((service) => service.resolved).map((service) => service.id),
    )
    return requestedExpandedNodeIds.filter((id) => expandableIds.has(id))
  }, [depth, requestedExpandedNodeIds, servicesQuery.data])
  const explorationRoots = useMemo(
    () => root ? [root, ...expandedNodeIds] : [],
    [expandedNodeIds, root],
  )
  const graphQuery = useQuery<GraphLoadResult>({
    queryKey: [
      'exploration-graph',
      catalogId,
      root,
      depth,
      direction,
      protocolsKey,
      expandedNodeIds.join(','),
      revisionId,
    ],
    queryFn: async ({ signal }) => {
      const results = await Promise.allSettled(
        explorationRoots.map((queryRoot) => api.graph(catalogId, {
          root: queryRoot,
          depth: queryRoot === root ? depth : 1,
          direction,
          protocols,
          revisionId,
        }, signal)),
      )
      const primary = results[0]
      if (primary?.status === 'rejected') throw asError(primary.reason)
      const responses: GraphResponse[] = []
      const failures: GraphLoadFailure[] = []
      results.forEach((result, index) => {
        if (result.status === 'fulfilled') {
          responses.push(result.value)
        } else {
          failures.push({
            serviceId: explorationRoots[index],
            error: asError(result.reason),
          })
        }
      })
      return { responses, failures }
    },
    enabled: Boolean(catalogId && root && revisionReady),
    placeholderData: (previous) => (
      previous?.responses.some((response) => response.rootServiceId === root)
        ? previous
        : undefined
    ),
  })
  const explorationAnalysis = useMemo(
    () => analyzeExplorationGraph(
      root,
      graphQuery.data?.responses ?? [],
      expandedNodeIds,
    ),
    [expandedNodeIds, graphQuery.data?.responses, root],
  )
  const effectiveExpandedNodeIds = explorationAnalysis.acceptedExpansionIds
  const queriedGraphData = explorationAnalysis.graph
  const graphData = queriedGraphData
    ?? (lastGoodGraphRef.current?.root === root ? lastGoodGraphRef.current.graph : undefined)
  const graphIsPending = graphQuery.isPending && !graphData
  const graphError = graphQuery.error

  useEffect(() => {
    setPendingActions({})
    setExhaustedServiceIds(new Set())
    setOptimisticExpandedParam(null)
    setNotice((current) => current?.type === 'progress' ? null : current)
  }, [explorationScope])

  useEffect(() => {
    if (
      optimisticExpandedParam !== null
      && optimisticExpandedParam === expandedParam
    ) {
      setOptimisticExpandedParam(null)
    }
  }, [expandedParam, optimisticExpandedParam])

  useEffect(() => {
    if (!queriedGraphData || graphQuery.isPlaceholderData) return
    lastGoodGraphRef.current = { root, graph: queriedGraphData }
  }, [graphQuery.isPlaceholderData, queriedGraphData, root])

  useEffect(() => {
    if (!servicesQuery.data || depth !== 1) return
    const normalized = expandedNodeIds.join(',')
    if (normalized !== expandedParam) {
      setOptimisticExpandedParam(normalized)
      updateParams({ expanded: normalized }, true)
    }
  }, [depth, expandedNodeIds, expandedParam, servicesQuery.data, updateParams])
  const statusQuery = useQuery({
    queryKey: ['catalog-status', catalogId],
    queryFn: () => api.status(catalogId),
  })
  const revisionsQuery = useQuery({
    queryKey: ['catalog-revisions', catalogId],
    queryFn: () => api.revisions(catalogId),
    enabled: Boolean(catalogId && revisionId),
  })
  const openedRevision = revisionsQuery.data?.find((item) => item.id === revisionId)
  const currentRevision = revisionsQuery.data?.find((item) => item.active)
  const graphViewSource = useMemo(
    () => ({ data: graphData, protocolsKey }),
    [graphData, protocolsKey],
  )
  const jsonExportUrl = root
    ? `/api/v1/catalogs/${catalogId}/graph/export.json?root=${encodeURIComponent(root)}&depth=${depth}&direction=${direction}&protocols=${protocols.join(',')}${revisionId ? `&revisionId=${encodeURIComponent(revisionId)}` : ''}`
    : '#'

  const visibleGraph = useMemo(() => {
    const candidateEdges = graphViewSource.data?.edges.filter(
      (edge) => !hiddenNodeIds.has(edge.source) && !hiddenNodeIds.has(edge.target),
    ) ?? []
    const reachable = new Set<string>(root && !hiddenNodeIds.has(root) ? [root] : [])
    let changed = true
    while (changed) {
      changed = false
      candidateEdges.forEach((edge) => {
        if (reachable.has(edge.source) && !reachable.has(edge.target)) {
          reachable.add(edge.target)
          changed = true
        }
        if (reachable.has(edge.target) && !reachable.has(edge.source)) {
          reachable.add(edge.source)
          changed = true
        }
      })
    }
    return {
      nodes: graphViewSource.data?.nodes.filter(
        (node) => !hiddenNodeIds.has(node.id) && reachable.has(node.id),
      ) ?? [],
      edges: candidateEdges.filter(
        (edge) => reachable.has(edge.source) && reachable.has(edge.target),
      ),
    }
  }, [graphViewSource, hiddenNodeIds, root])
  const visibleGraphNodes = visibleGraph.nodes
  const visibleGraphEdges = visibleGraph.edges

  useEffect(() => {
    if (!notice || notice.type === 'progress') return
    const timeout = window.setTimeout(() => setNotice(null), 8_000)
    return () => window.clearTimeout(timeout)
  }, [notice])

  useEffect(() => {
    if (
      graphQuery.isFetching
      || graphQuery.isPlaceholderData
      || !graphQuery.data
      || Object.keys(pendingActions).length === 0
    ) return

    const completedActions = Object.values(pendingActions)
      .filter((action) => (
        action.scope === explorationScope
        && (
          action.action === 'expand'
            ? expandedNodeIds.includes(action.serviceId)
            : !expandedNodeIds.includes(action.serviceId)
        )
      ))
    const staleActionIds = Object.values(pendingActions)
      .filter((action) => action.scope !== explorationScope)
      .map((action) => action.serviceId)
    const notices: MapNoticeState[] = []
    const exhaustedIds: string[] = []
    let shouldFitExpandedNodes = false

    completedActions.forEach((action) => {
      const failure = graphQuery.data.failures.find(
        (candidate) => candidate.serviceId === action.serviceId,
      )
      if (failure) {
        notices.push({
          type: 'error',
          title: `Не удалось раскрыть ${action.displayName}`,
          message: 'Остальная карта сохранена. Повторите попытку.',
        })
        return
      }

      if (action.action === 'expand') {
        const contribution = explorationAnalysis.contributions[action.serviceId]
        const status = contribution?.status ?? 'MISSING'
        const visibleNodeIds = new Set(visibleGraphNodes.map((node) => node.id))
        const visibleEdgeIds = new Set(visibleGraphEdges.map((edge) => edge.id))
        const addedNodes = contribution?.addedNodeIds.filter(
          (id) => visibleNodeIds.has(id),
        ).length ?? 0
        const addedEdges = contribution?.addedEdgeIds.filter(
          (id) => visibleEdgeIds.has(id),
        ).length ?? 0
        notices.push(expansionNotice(action.displayName, status, addedNodes, addedEdges))
        if (status === 'ADDED' && addedNodes > 0) shouldFitExpandedNodes = true
        if (status === 'NO_RELATIONS' || status === 'ALREADY_VISIBLE') {
          exhaustedIds.push(action.serviceId)
        }
        return
      }

      const removedNodes = [...action.visibleNodeIds].filter(
        (id) => !visibleGraphNodes.some((node) => node.id === id),
      ).length
      const removedEdges = [...action.visibleEdgeIds].filter(
        (id) => !visibleGraphEdges.some((edge) => edge.id === id),
      ).length
      notices.push(collapseNotice(action.displayName, removedNodes, removedEdges))
    })

    const completedIds = new Set([
      ...completedActions.map((action) => action.serviceId),
      ...staleActionIds,
    ])
    setPendingActions((current) => Object.fromEntries(
      Object.entries(current).filter(([serviceId]) => !completedIds.has(serviceId)),
    ))
    if (exhaustedIds.length) {
      setExhaustedServiceIds((current) => new Set([...current, ...exhaustedIds]))
    }
    if (shouldFitExpandedNodes) setFitRequest((current) => current + 1)
    if (notices.length === 1) {
      setNotice(notices[0])
    } else if (notices.length > 1) {
      setNotice({
        type: notices.some((item) => item.type === 'error') ? 'error' : 'success',
        title: 'Карта обновлена',
        message: notices.map((item) => item.title).join(' · '),
      })
    }
  }, [
    explorationAnalysis.contributions,
    explorationScope,
    expandedNodeIds,
    graphQuery.data,
    graphQuery.isFetching,
    graphQuery.isPlaceholderData,
    pendingActions,
    visibleGraphEdges,
    visibleGraphNodes,
  ])

  useEffect(() => {
    if (
      graphQuery.isFetching
      || graphQuery.isPlaceholderData
      || !graphQuery.data
    ) return
    const visibleNodeIds = new Set(visibleGraphNodes.map((node) => node.id))
    const acceptedIds = new Set(
      effectiveExpandedNodeIds.filter((id) => visibleNodeIds.has(id)),
    )
    const normalized = expandedNodeIds
      .filter((id) => acceptedIds.has(id) || Boolean(pendingActions[id]))
      .join(',')
    if (normalized !== expandedParam) {
      setOptimisticExpandedParam(normalized)
      updateParams({ expanded: normalized }, true)
    }
  }, [
    effectiveExpandedNodeIds,
    expandedNodeIds,
    expandedParam,
    graphQuery.data,
    graphQuery.isFetching,
    graphQuery.isPlaceholderData,
    pendingActions,
    updateParams,
    visibleGraphNodes,
  ])

  useEffect(() => {
    if (graphQuery.isFetching || graphQuery.isPlaceholderData) return
    const visibleNodeIds = new Set(visibleGraphNodes.map((node) => node.id))
    const visibleEdgeIds = new Set(
      groupGraphEdges(visibleGraphEdges).map((edge) => edge.id),
    )
    if (
      (selectedNodeId && !visibleNodeIds.has(selectedNodeId))
      || (selectedEdgeId && !visibleEdgeIds.has(selectedEdgeId))
    ) {
      clearSelection()
    }
  }, [
    clearSelection,
    graphQuery.isFetching,
    graphQuery.isPlaceholderData,
    selectedEdgeId,
    selectedNodeId,
    visibleGraphEdges,
    visibleGraphNodes,
  ])

  const visualEdgeGroups = useMemo(
    () => groupGraphEdges(visibleGraphEdges),
    [visibleGraphEdges],
  )
  const compactEdgeIds = useMemo(
    () => denseVisualEdgeIds(visualEdgeGroups),
    [visualEdgeGroups],
  )

  const hiddenNodes = useMemo(
    () => [...hiddenNodeIds].map((id) => {
      const node = graphData?.nodes.find((candidate) => candidate.id === id)
      return { id, displayName: node?.displayName ?? id }
    }),
    [graphData, hiddenNodeIds],
  )
  const mapSearchNodes = useMemo(() => {
    const visibleNodeIds = new Set(visibleGraphNodes.map((node) => node.id))
    return graphData?.nodes
      .filter((node) => visibleNodeIds.has(node.id) || hiddenNodeIds.has(node.id))
      .map((node) => ({
        id: node.id,
        displayName: node.displayName,
        level: node.level,
        root: node.id === root,
        hidden: hiddenNodeIds.has(node.id),
      })) ?? []
  }, [graphData, hiddenNodeIds, root, visibleGraphNodes])
  const expandedNodes = useMemo(
    () => effectiveExpandedNodeIds.map((id) => {
      const service = servicesQuery.data?.find((candidate) => candidate.id === id)
      return { id, displayName: service?.displayName ?? id }
    }),
    [effectiveExpandedNodeIds, servicesQuery.data],
  )
  const nodeDimensions = useMemo(() => new Map(
    visibleGraphNodes.map((node) => {
      const external = Boolean(externalMessagingProtocol(node.id))
      return [
        node.id,
        serviceNodeDimensions({
          label: node.displayName,
          root: node.id === root,
          external,
          warnings: node.diagnosticCounts.warning + node.diagnosticCounts.error,
        }),
      ]
    }),
  ), [visibleGraphNodes, root])
  const layoutNodes = useMemo(() => visibleGraphNodes.map((node) => ({
    id: node.id,
    level: node.level,
    width: nodeDimensions.get(node.id)?.width ?? 220,
    height: nodeDimensions.get(node.id)?.height ?? 72,
  })), [nodeDimensions, visibleGraphNodes])
  const layoutEdges = useMemo(() => visualEdgeGroups.map((edge) => ({
    id: edge.id,
    source: edge.source,
    target: edge.target,
  })), [visualEdgeGroups])
  const layoutState = useGraphLayout(layoutNodes, layoutEdges, layout, direction)
  useEffect(() => {
    if (!focusRelationId || layoutState.pending || focusedRelationRef.current === focusRelationId) return
    const group = visualEdgeGroups.find((edge) => edge.relationIds.includes(focusRelationId))
    if (!group) return
    selectEdge(group.id)
    focusedRelationRef.current = focusRelationId
  }, [focusRelationId, layoutState.pending, selectEdge, visualEdgeGroups])
  const edgeRouteOffsets = useMemo(() => {
    if (layoutState.pending) return {}
    const routingNodes = visibleGraphNodes.flatMap((node) => {
      const position = layoutState.positions[node.id]
      const dimensions = nodeDimensions.get(node.id)
      if (!position || !dimensions) return []
      return [{
        id: node.id,
        x: position.x,
        y: position.y,
        width: dimensions.width,
        height: dimensions.height,
      }]
    })
    return calculateEdgeRouteOffsets(
      routingNodes,
      visualEdgeGroups.map((edge) => ({
        id: edge.id,
        source: edge.source,
        target: edge.target,
      })),
    )
  }, [
    layoutState.pending,
    layoutState.positions,
    nodeDimensions,
    visibleGraphNodes,
    visualEdgeGroups,
  ])

  const nodes = useMemo<ServiceFlowNode[]>(() => (
    visibleGraphNodes.map((node) => {
      const dimensions = nodeDimensions.get(node.id) ?? { width: 220, height: 72 }
      return {
        id: node.id,
        type: 'service',
        position: layoutState.positions[node.id] ?? { x: 0, y: 0 },
        width: dimensions.width,
        height: dimensions.height,
        measured: {
          width: dimensions.width,
          height: dimensions.height,
        },
        selected: selectedNodeId === node.id,
        data: {
          label: node.displayName,
          level: node.level,
          root: node.id === root,
          expanded: effectiveExpandedNodeIds.includes(node.id),
          resolved: node.resolved,
          warnings: node.diagnosticCounts.warning + node.diagnosticCounts.error,
          width: dimensions.width,
          height: dimensions.height,
          externalProtocol: externalMessagingProtocol(node.id),
        },
      }
    })
  ), [effectiveExpandedNodeIds, visibleGraphNodes, layoutState.positions, nodeDimensions, root, selectedNodeId])

  const edges = useMemo<ProtocolFlowEdge[]>(() => (
    visualEdgeGroups.map((edge) => {
      const forward = edge.directions.find((candidate) => (
        candidate.source === edge.source && candidate.target === edge.target
      ))
      const reverse = edge.source === edge.target
        ? undefined
        : edge.directions.find((candidate) => (
            candidate.source === edge.target && candidate.target === edge.source
          ))
      return {
        id: edge.id,
        source: edge.source,
        target: edge.target,
        type: 'protocol',
        selected: selectedEdgeId === edge.id,
        markerStart: reverse
          ? {
              type: MarkerType.ArrowClosed,
              width: 18,
              height: 18,
              color: relationStrokeColor(reverse.protocols),
            }
          : undefined,
        markerEnd: forward
          ? {
              type: MarkerType.ArrowClosed,
              width: 18,
              height: 18,
              color: relationStrokeColor(forward.protocols),
            }
          : undefined,
        data: {
          protocols: edge.protocols,
          directions: edge.directions,
          relationIds: edge.relationIds,
          compact: compactEdgeIds.has(edge.id),
          routeOffset: edgeRouteOffsets[edge.id] ?? 0,
        },
      }
    })
  ), [compactEdgeIds, edgeRouteOffsets, visualEdgeGroups, selectedEdgeId])

  const fitBounds = useMemo(() => symmetricGraphBounds(
    visibleGraphNodes.flatMap((node) => {
      const position = layoutState.positions[node.id]
      const dimensions = nodeDimensions.get(node.id)
      return position && dimensions
        ? [{ id: node.id, ...position, ...dimensions }]
        : []
    }),
    root,
  ), [layoutState.positions, nodeDimensions, root, visibleGraphNodes])

  const minimumGraphZoom = visibleGraphNodes.length > 48
    ? 0.08
    : visibleGraphNodes.length > 24 ? 0.12 : 0.2

  const fitGraph = useCallback((duration = 0) => {
    if (!flow) return Promise.resolve(false)
    if (!fitBounds) return Promise.resolve(false)
    const canvas = mapCaptureRef.current
    if (canvas) {
      const symmetricViewport = getViewportForBounds(
        fitBounds,
        canvas.clientWidth,
        canvas.clientHeight,
        minimumGraphZoom,
        1.8,
        0.2,
      )
      if (symmetricViewport.zoom <= minimumGraphZoom + Number.EPSILON) {
        return flow.fitView({ padding: 0.2, duration })
      }
    }
    return flow.fitBounds(fitBounds, { padding: 0.2, duration })
  }, [fitBounds, flow, minimumGraphZoom])

  useEffect(() => {
    const scope = `${catalogId}|${root}|${depth}|${layout}`
    if (
      !flow ||
      layoutState.pending ||
      !Object.keys(layoutState.positions).length ||
      fittedScopeRef.current === scope
    ) return
    let cancelled = false
    const timeout = window.setTimeout(() => {
      void (async () => {
        await fitGraph()
        if (cancelled) return
        if (!cancelled) fittedScopeRef.current = scope
      })()
    }, 50)
    return () => {
      cancelled = true
      window.clearTimeout(timeout)
    }
  }, [catalogId, depth, fitGraph, flow, layout, layoutState.pending, layoutState.positions, root])

  useEffect(() => {
    if (
      fitRequest === 0
      || !flow
      || layoutState.pending
      || !Object.keys(layoutState.positions).length
    ) return
    const timeout = window.setTimeout(() => {
      void fitGraph(350)
      setFitRequest(0)
    }, 50)
    return () => window.clearTimeout(timeout)
  }, [fitGraph, fitRequest, flow, layoutState.pending, layoutState.positions])

  const applyHover = useCallback((target: Exclude<HoverTarget, null>) => {
    const container = mapCaptureRef.current
    if (!container) return
    hoverTargetRef.current = target

    const highlightedNodes = new Set<string>()
    const highlightedEdges = new Set<string>()
    if (target.kind === 'node') {
      highlightedNodes.add(target.id)
      visualEdgeGroups.forEach((edge) => {
        if (edge.source === target.id || edge.target === target.id) {
          highlightedNodes.add(edge.source)
          highlightedNodes.add(edge.target)
          highlightedEdges.add(edge.id)
        }
      })
    } else {
      const edge = visualEdgeGroups.find((candidate) => candidate.id === target.id)
      if (edge) {
        highlightedNodes.add(edge.source)
        highlightedNodes.add(edge.target)
        highlightedEdges.add(edge.id)
      }
    }

    container.querySelectorAll<HTMLElement>('.react-flow__node').forEach((element) => {
      element.classList.toggle('is-hover-dimmed', !highlightedNodes.has(element.dataset.id ?? ''))
    })
    container.querySelectorAll<SVGGElement>('.react-flow__edge').forEach((element) => {
      const highlighted = highlightedEdges.has(element.dataset.id ?? '')
      element.classList.toggle('is-hover-dimmed', !highlighted)
      element.classList.toggle('is-hover-emphasized', highlighted)
    })
    container
      .querySelectorAll<HTMLElement | SVGPathElement>('.edge-label, .edge-label-connector')
      .forEach((element) => {
        const edgeId = element.dataset.edgeId ?? ''
        const expanded = target.kind === 'edge' && edgeId === target.id
        const hideCompactContext = target.kind === 'edge' &&
          element.classList.contains('edge-label--compact') &&
          edgeId !== target.id
        element.classList.toggle('is-hover-emphasized', expanded)
        element.classList.toggle('is-hover-context-hidden', hideCompactContext)
      })
  }, [visualEdgeGroups])

  const clearHover = useCallback((target: Exclude<HoverTarget, null>) => {
    const current = hoverTargetRef.current
    if (!current || current.kind !== target.kind || current.id !== target.id) return
    hoverTargetRef.current = null
    mapCaptureRef.current
      ?.querySelectorAll('.is-hover-dimmed, .is-hover-emphasized, .is-hover-context-hidden')
      .forEach((element) => element.classList.remove(
        'is-hover-dimmed',
        'is-hover-emphasized',
        'is-hover-context-hidden',
      ))
  }, [])

  useEffect(() => {
    const close = (event: KeyboardEvent) => {
      if (event.key === 'Escape') clearSelection()
    }
    window.addEventListener('keydown', close)
    return () => window.removeEventListener('keydown', close)
  }, [clearSelection])

  const toggleProtocol = (protocol: RelationProtocol) => {
    setParams((current) => {
      const nextParams = new URLSearchParams(current)
      const currentProtocols = parseProtocols(current.get('protocols'))
      const nextProtocols = currentProtocols.includes(protocol)
        ? currentProtocols.filter((value) => value !== protocol)
        : [...currentProtocols, protocol]
      if (nextProtocols.length) {
        nextParams.set('protocols', nextProtocols.join(','))
      } else {
        nextParams.delete('protocols')
      }
      return nextParams
    })
  }

  const setHiddenNodes = useCallback((ids: Set<string>) => {
    updateParams({ hidden: [...ids].sort().join(',') })
  }, [updateParams])

  const setExpandedNodes = (ids: string[]) => {
    const normalized = [...new Set(ids)].filter((id) => id !== root).join(',')
    setOptimisticExpandedParam(normalized)
    updateParams({ expanded: normalized })
  }

  const changeRoot = (serviceId: string) => {
    const nextHidden = new Set(hiddenNodeIds)
    nextHidden.delete(serviceId)
    setOptimisticExpandedParam('')
    updateParams({
      root: serviceId,
      hidden: [...nextHidden].sort().join(','),
      expanded: '',
    })
  }

  const beginGraphAction = (
    action: PendingGraphAction['action'],
    serviceId: string,
    displayName: string,
  ) => {
    setPendingActions((current) => ({
      ...current,
      [serviceId]: {
        action,
        serviceId,
        displayName,
        scope: explorationScope,
        visibleNodeIds: new Set(visibleGraphNodes.map((node) => node.id)),
        visibleEdgeIds: new Set(visibleGraphEdges.map((edge) => edge.id)),
      },
    }))
    setNotice({
      type: 'progress',
      title: action === 'expand'
        ? `Ищем соседей ${displayName}`
        : `Сворачиваем ветку ${displayName}`,
      message: action === 'expand'
        ? 'Проверяем прямые связи по текущим фильтрам.'
        : 'Пересчитываем общие сервисы и связи.',
    })
  }

  const collapseExpandedNode = (serviceId: string) => {
    if (!expandedNodeIds.includes(serviceId)) return
    const displayName = graphData?.nodes.find(
      (node) => node.id === serviceId,
    )?.displayName ?? serviceId
    setExhaustedServiceIds(new Set())
    beginGraphAction('collapse', serviceId, displayName)
    setExpandedNodes(expandedNodeIds.filter((id) => id !== serviceId))
  }

  const toggleExpandedNode = (serviceId: string) => {
    if (depth !== 1 || serviceId === root) return
    if (expandedNodeIds.includes(serviceId)) {
      collapseExpandedNode(serviceId)
      return
    }
    const displayName = graphData?.nodes.find((node) => node.id === serviceId)?.displayName ?? serviceId
    setExhaustedServiceIds(new Set())
    beginGraphAction('expand', serviceId, displayName)
    setExpandedNodes([...expandedNodeIds, serviceId])
  }

  const collapseAllExpandedNodes = () => {
    if (!effectiveExpandedNodeIds.length) return
    const nextActions = Object.fromEntries(effectiveExpandedNodeIds.map((serviceId) => {
      const displayName = graphData?.nodes.find(
        (node) => node.id === serviceId,
      )?.displayName ?? serviceId
      return [serviceId, {
        action: 'collapse' as const,
        serviceId,
        displayName,
        scope: explorationScope,
        visibleNodeIds: new Set(visibleGraphNodes.map((node) => node.id)),
        visibleEdgeIds: new Set(visibleGraphEdges.map((edge) => edge.id)),
      }]
    }))
    setPendingActions((current) => ({ ...current, ...nextActions }))
    setExhaustedServiceIds(new Set())
    setNotice({
      type: 'progress',
      title: 'Сворачиваем раскрытые ветки',
      message: 'Общие элементы останутся на карте.',
    })
    setExpandedNodes([])
  }

  const hideNode = (serviceId: string) => {
    if (serviceId === root) return
    const nextHidden = new Set([...hiddenNodeIds, serviceId])
    const nextExpanded = expandedNodeIds.filter((id) => id !== serviceId).join(',')
    setOptimisticExpandedParam(nextExpanded)
    updateParams({
      hidden: [...nextHidden].sort().join(','),
      expanded: nextExpanded,
    })
    clearSelection()
  }

  const focusMapNode = useCallback((serviceId: string) => {
    const position = layoutState.positions[serviceId]
    const dimensions = nodeDimensions.get(serviceId)
    if (!flow || !position || !dimensions) return false
    selectNode(serviceId)
    void flow.setCenter(
      position.x + dimensions.width / 2,
      position.y + dimensions.height / 2,
      {
        zoom: Math.min(1.1, Math.max(0.85, flow.getZoom())),
        duration: 350,
      },
    )
    return true
  }, [flow, layoutState.positions, nodeDimensions, selectNode])

  const showMapNode = useCallback((serviceId: string) => {
    if (hiddenNodeIds.has(serviceId)) {
      pendingFocusNodeRef.current = serviceId
      const next = new Set(hiddenNodeIds)
      next.delete(serviceId)
      setHiddenNodes(next)
      return
    }
    focusMapNode(serviceId)
  }, [focusMapNode, hiddenNodeIds, setHiddenNodes])

  useEffect(() => {
    const serviceId = pendingFocusNodeRef.current
    if (
      !serviceId
      || layoutState.pending
      || !visibleGraphNodes.some((node) => node.id === serviceId)
    ) return
    const timeout = window.setTimeout(() => {
      if (focusMapNode(serviceId)) pendingFocusNodeRef.current = null
    }, 50)
    return () => window.clearTimeout(timeout)
  }, [focusMapNode, layoutState.pending, visibleGraphNodes])

  const currentSavedState = useMemo<SavedMapState>(() => ({
    schemaVersion: 1,
    rootServiceIds: root ? [root] : [],
    depth,
    expandedServiceIds: depth === 1 ? [...expandedNodeIds].sort() : [],
    hiddenServiceIds: [...hiddenNodeIds].sort(),
    protocols: [...protocols].sort() as RelationProtocol[],
    direction,
    layout,
    viewport: LEGACY_VIEWPORT,
    selectedElement: selectedNodeId
      ? `node:${selectedNodeId}`
      : selectedEdgeId ? `edge:${selectedEdgeId}` : null,
  }), [depth, direction, expandedNodeIds, hiddenNodeIds, layout, protocols, root, selectedEdgeId, selectedNodeId])
  const dirty = Boolean(savedMapId && savedBaseline && (
    !savedMapStatesEqual(currentSavedState, savedBaseline)
  ))
  const canEditOpenedMap = savedMapQuery.data?.currentUserRole !== 'VIEWER'

  useEffect(() => {
    if (!dirty) return
    const warn = (event: BeforeUnloadEvent) => event.preventDefault()
    window.addEventListener('beforeunload', warn)
    return () => window.removeEventListener('beforeunload', warn)
  }, [dirty])

  const shouldBlockNavigation = useCallback<BlockerFunction>(({
    currentLocation,
    nextLocation,
    historyAction,
  }) => dirty && (
    historyAction === 'POP'
    || currentLocation.pathname !== nextLocation.pathname
  ), [dirty])
  const navigationBlocker = useBlocker(shouldBlockNavigation)

  useEffect(() => {
    if (navigationBlocker.state !== 'blocked') return
    if (window.confirm('На карте есть несохранённые изменения. Покинуть страницу без сохранения?')) {
      navigationBlocker.proceed()
    } else {
      navigationBlocker.reset()
    }
  }, [navigationBlocker])

  useEffect(() => {
    const selected = pendingSelectedElementRef.current
    if (!selected || layoutState.pending) return
    if (selected.startsWith('node:')) {
      const id = selected.slice(5)
      if (!visibleGraphNodes.some((node) => node.id === id)) return
      selectNode(id)
    } else if (selected.startsWith('edge:')) {
      const id = selected.slice(5)
      if (!visualEdgeGroups.some((edge) => edge.id === id)) return
      selectEdge(id)
    }
    pendingSelectedElementRef.current = null
  }, [layoutState.pending, selectEdge, selectNode, visibleGraphNodes, visualEdgeGroups])

  const acceptSavedMap = useCallback((savedMap: Awaited<ReturnType<typeof api.createSavedMap>>) => {
    restoredSavedMapRef.current = `${savedMap.id}|${savedMap.version}`
    setSavedBaseline(savedMap.state)
    setVersionConflict(null)
    queryClient.setQueryData(['saved-map', catalogId, savedMap.id], savedMap)
    void queryClient.invalidateQueries({ queryKey: ['saved-maps', catalogId] })
    updateParams({ savedMap: savedMap.id })
  }, [catalogId, queryClient, updateParams])

  const saveExistingMap = async () => {
    const savedMap = savedMapQuery.data
    if (!savedMap || savePending || !root) return
    setSavePending(true)
    setSaveError('')
    try {
      const updated = await api.updateSavedMap(catalogId, savedMap.id, {
        name: savedMap.name,
        description: savedMap.description,
        catalogRevisionId: savedMap.catalogRevisionId,
        state: currentSavedState,
        version: savedMap.version,
      })
      acceptSavedMap(updated)
      setNotice({ type: 'success', title: 'Карта сохранена', message: 'Все изменения записаны.' })
    } catch (value) {
      if (value instanceof ApiError && value.code === 'SAVED_MAP_VERSION_CONFLICT') {
        setVersionConflict(Number(value.details?.actualVersion) || savedMap.version + 1)
        setNotice(null)
        return
      }
      const message = value instanceof Error ? value.message : 'Не удалось сохранить карту'
      setSaveError(message)
      setNotice({ type: 'error', title: 'Не удалось сохранить карту', message })
    } finally {
      setSavePending(false)
    }
  }

  const reloadSavedMap = async () => {
    if (savePending) return
    setSavePending(true)
    const refreshed = await savedMapQuery.refetch()
    setSavePending(false)
    if (refreshed.isError || !refreshed.data) {
      setNotice({
        type: 'error',
        title: 'Не удалось загрузить актуальную версию',
        message: refreshed.error?.message ?? 'Повторите попытку позже.',
      })
      return
    }
    setVersionConflict(null)
    setNotice({
      type: 'success',
      title: 'Загружена актуальная версия',
      message: 'Несохранённые локальные изменения заменены состоянием с сервера.',
    })
  }

  const createSavedMap = async (name: string, description: string, visibility: SavedMapVisibility) => {
    if (!root || savePending) return
    setSavePending(true)
    setSaveError('')
    try {
      const created = await api.createSavedMap(catalogId, {
        name,
        description: description || null,
        catalogRevisionId: revisionId,
        visibility: saveDialogMode === 'new' ? visibility : 'PRIVATE',
        state: currentSavedState,
      })
      acceptSavedMap(created)
      setSaveDialogMode(null)
      setNotice({ type: 'success', title: 'Карта сохранена', message: 'Её можно открыть во вкладке «Сохранённые карты».' })
    } catch (value) {
      setSaveError(value instanceof Error ? value.message : 'Не удалось сохранить карту')
    } finally {
      setSavePending(false)
    }
  }

  const selectedNode = visibleGraphNodes.find((node) => node.id === selectedNodeId)
  const selectedEdges = visualEdgeGroups.find((edge) => edge.id === selectedEdgeId)?.relations
  const expandedCompactEdge = Boolean(selectedEdgeId && compactEdgeIds.has(selectedEdgeId))

  return (
    <AppShell
      catalogId={catalogId}
      title="Карта зависимостей"
      context={savedMapQuery.data ? (
        <span className={`save-status ${dirty ? 'save-status--dirty' : ''}`}>
          <span className="status-dot" />
          {dirty
            ? 'Есть несохранённые изменения'
            : `Сохранено ${formatSavedTime(savedMapQuery.data.updatedAt)} · ${savedMapQuery.data.name}`}
          {openedRevision && <span className={`map-revision-context ${openedRevision.active ? '' : 'is-outdated'}`}>
            Версия каталога v{openedRevision.number}{!openedRevision.active && currentRevision ? ` · доступна v${currentRevision.number}` : ''}
          </span>}
        </span>
      ) : undefined}
      actions={(
        <>
          {savedMapQuery.data && (
            <button className="secondary-button" onClick={() => setSaveDialogMode('copy')} disabled={!graphData || savePending}>
              Сохранить как
            </button>
          )}
          {(!savedMapQuery.data || canEditOpenedMap) && <button
            className="primary-button primary-button--header"
            onClick={() => savedMapQuery.data ? void saveExistingMap() : setSaveDialogMode('new')}
            disabled={!graphData || savePending || Boolean(savedMapQuery.data && !dirty)}
          >
            {savePending ? <LoaderCircle className="spin" size={17} /> : <Save size={17} />}
            {savedMapQuery.data ? 'Сохранить' : 'Сохранить карту'}
          </button>}
          <button className="secondary-button" onClick={() => setExportOpen(true)} disabled={!graphData}>
            <Download size={17} /> Экспорт
          </button>
        </>
      )}
    >
      <div className="map-workspace">
        <MapToolbar
          services={servicesQuery.data ?? []}
          root={root}
          depth={depth}
          direction={direction}
          protocols={protocols}
          layout={layout}
          mapNodes={mapSearchNodes}
          hiddenNodes={hiddenNodes}
          expandedNodes={expandedNodes}
          onRootChange={changeRoot}
          onDepthChange={(value) => updateParams({
            depth: String(value),
            expanded: value === 1 ? expandedNodeIds.join(',') : '',
          })}
          onDirectionChange={(value) => updateParams({ direction: value })}
          onProtocolToggle={toggleProtocol}
          onLayoutChange={(value) => updateParams({ layout: value })}
          onShowMapNode={showMapNode}
          onHideMapNode={hideNode}
          onFitView={() => void fitGraph(350)}
          onReset={() => setParams({ root, depth: '1', direction: 'BOTH', protocols: defaultProtocols.join(','), layout: 'RADIAL' })}
          onRestoreHidden={(id) => {
            const next = new Set(hiddenNodeIds)
            next.delete(id)
            setHiddenNodes(next)
          }}
          onRestoreAllHidden={() => setHiddenNodes(new Set())}
          onCollapseExpanded={collapseExpandedNode}
          onCollapseAllExpanded={collapseAllExpandedNodes}
        />

        <div
          className={`map-canvas${expandedCompactEdge ? ' has-expanded-compact-edge' : ''}`}
          ref={mapCaptureRef}
        >
          {graphIsPending && <div className="map-state">Строим карту…</div>}
          {layoutState.pending && <div className="map-state">Рассчитываем расположение…</div>}
          {layoutState.warning && <div className="layout-warning">{layoutState.warning}</div>}
          {layoutState.error && <div className="layout-warning layout-warning--error">ELK fallback: {layoutState.error}</div>}
          {graphError && !graphData && <div className="map-state map-state--error">{graphError.message}</div>}
          {savedMapQuery.isError && <div className="map-state map-state--error">Не удалось открыть сохранённую карту: {savedMapQuery.error.message}</div>}
          {graphData && visibleGraphNodes.length === 0 && <div className="map-state">Нет связей для выбранных фильтров</div>}
          {versionConflict && (
            <VersionConflictNotice
              actualVersion={versionConflict}
              pending={savePending}
              onReload={() => void reloadSavedMap()}
              onSaveCopy={() => {
                setVersionConflict(null)
                setSaveDialogMode('copy')
              }}
              onClose={() => setVersionConflict(null)}
            />
          )}
          {notice && <MapNotice notice={notice} onClose={() => setNotice(null)} />}
          <ReactFlow<ServiceFlowNode, ProtocolFlowEdge>
            nodes={nodes}
            edges={edges}
            nodeTypes={nodeTypes}
            edgeTypes={edgeTypes}
            onInit={setFlow}
            onNodeClick={(_, node) => selectNode(node.id)}
            onNodeDoubleClick={(_, node) => {
              if (!node.data.externalProtocol) changeRoot(node.id)
            }}
            onEdgeClick={(_, edge) => selectEdge(edge.id)}
            onNodeMouseEnter={(_, node) => applyHover({ kind: 'node', id: node.id })}
            onNodeMouseLeave={(_, node) => clearHover({ kind: 'node', id: node.id })}
            onEdgeMouseEnter={(_, edge) => applyHover({ kind: 'edge', id: edge.id })}
            onEdgeMouseLeave={(_, edge) => clearHover({ kind: 'edge', id: edge.id })}
            onPaneClick={clearSelection}
            minZoom={minimumGraphZoom}
            maxZoom={1.8}
          >
            <Background variant={BackgroundVariant.Dots} gap={24} size={1} color="#d9deea" />
            <Controls showInteractive={false} />
            {minimapVisible && <MiniMap pannable zoomable nodeStrokeWidth={3} />}
          </ReactFlow>
          {(selectedNode || selectedEdges) && (
            <DetailsPanel
              catalogId={catalogId}
              revisionId={revisionId}
              node={selectedNode}
              edges={selectedEdges}
              onClose={clearSelection}
              onMakeRoot={changeRoot}
              onToggleExpansion={toggleExpandedNode}
              canExpandNode={depth === 1 && Boolean(selectedNode?.resolved) && selectedNode?.id !== root}
              expanded={Boolean(selectedNode && effectiveExpandedNodeIds.includes(selectedNode.id))}
              updating={Boolean(selectedNode && pendingActions[selectedNode.id])}
              exhausted={Boolean(selectedNode && exhaustedServiceIds.has(selectedNode.id))}
              onHideNode={hideNode}
              canHideNode={selectedNode?.id !== root}
            />
          )}
        </div>
      </div>
      <ExportDialog
        open={exportOpen}
        onClose={() => setExportOpen(false)}
        captureElement={mapCaptureRef.current}
        catalogId={catalogId}
        catalogName={statusQuery.data?.name ?? undefined}
        root={root}
        jsonUrl={jsonExportUrl}
      />
      <SaveMapDialog
        open={saveDialogMode !== null}
        title={saveDialogMode === 'copy' ? 'Сохранить как новую карту' : 'Сохранить карту'}
        initialName={saveDialogMode === 'copy' ? `${savedMapQuery.data?.name ?? 'Карта'} — копия` : ''}
        initialDescription={saveDialogMode === 'copy' ? savedMapQuery.data?.description : ''}
        allowVisibility={saveDialogMode === 'new'}
        pending={savePending}
        error={saveError}
        onClose={() => {
          if (!savePending) {
            setSaveDialogMode(null)
            setSaveError('')
          }
        }}
        onSubmit={(name, description, visibility) => void createSavedMap(name, description, visibility)}
      />
    </AppShell>
  )

}

function formatSavedTime(value: string) {
  return new Intl.DateTimeFormat('ru-RU', { hour: '2-digit', minute: '2-digit' }).format(new Date(value))
}

function clamp(value: number, min: number, max: number) {
  if (Number.isNaN(value)) return min
  return Math.min(max, Math.max(min, value))
}

function parseDirection(value: string | null): GraphDirection {
  return value === 'OUTGOING' || value === 'INCOMING' ? value : 'BOTH'
}

function parseProtocols(value: string | null): RelationProtocol[] {
  const allowed: RelationProtocol[] = ['REST', 'KAFKA', 'RABBITMQ', 'MESSAGING', 'UNKNOWN']
  const parsed = value?.split(',').filter((item): item is RelationProtocol => allowed.includes(item as RelationProtocol))
  return parsed?.length ? parsed : defaultProtocols
}

function parseLayout(value: string | null): LayoutMode {
  return value === 'LAYERED' ? 'LAYERED' : 'RADIAL'
}

function externalMessagingProtocol(nodeId: string): RelationProtocol | undefined {
  if (nodeId.startsWith('external:messaging:kafka:')) return 'KAFKA'
  if (nodeId.startsWith('external:messaging:rabbitmq:')) return 'RABBITMQ'
  if (nodeId.startsWith('external:messaging:unknown:')) return 'MESSAGING'
  return undefined
}

function MapNotice({
  notice,
  onClose,
}: {
  notice: MapNoticeState
  onClose: () => void
}) {
  const icon = notice.type === 'progress'
    ? <LoaderCircle className="map-notice__spinner" size={20} />
    : notice.type === 'success'
      ? <CheckCircle2 size={20} />
      : notice.type === 'error'
        ? <CircleAlert size={20} />
        : <Info size={20} />
  return (
    <aside
      className={`map-notice map-notice--${notice.type}`}
      role={notice.type === 'error' ? 'alert' : 'status'}
      aria-live={notice.type === 'error' ? 'assertive' : 'polite'}
    >
      <span className="map-notice__icon">{icon}</span>
      <div>
        <strong>{notice.title}</strong>
        {notice.message && <span>{notice.message}</span>}
      </div>
      <button type="button" onClick={onClose} aria-label="Закрыть уведомление">
        <X size={15} />
      </button>
    </aside>
  )
}

function VersionConflictNotice({
  actualVersion,
  pending,
  onReload,
  onSaveCopy,
  onClose,
}: {
  actualVersion: number
  pending: boolean
  onReload: () => void
  onSaveCopy: () => void
  onClose: () => void
}) {
  return (
    <aside className="map-notice map-notice--error map-notice--conflict" role="alert" aria-live="assertive">
      <span className="map-notice__icon"><CircleAlert size={20} /></span>
      <div>
        <strong>Карта уже изменена в другой сессии</strong>
        <span>На сервере уже версия {actualVersion}. Ваши изменения сохранены на экране: загрузите актуальную версию или создайте независимую копию.</span>
        <div className="map-notice__actions">
          <button type="button" className="secondary-button" disabled={pending} onClick={onReload}>
            Загрузить актуальную
          </button>
          <button type="button" className="primary-button primary-button--compact" disabled={pending} onClick={onSaveCopy}>
            Сохранить как копию
          </button>
        </div>
      </div>
      <button type="button" onClick={onClose} aria-label="Закрыть уведомление о конфликте">
        <X size={15} />
      </button>
    </aside>
  )
}

function formatCount(value: number, forms: [string, string, string]) {
  const mod100 = value % 100
  const mod10 = value % 10
  const form = inRange(mod100, 11, 14)
    ? forms[2]
    : mod10 === 1
      ? forms[0]
      : inRange(mod10, 2, 4) ? forms[1] : forms[2]
  return `${value} ${form}`
}

function expansionNotice(
  displayName: string,
  status: ExpansionContributionStatus,
  addedNodes: number,
  addedEdges: number,
): MapNoticeState {
  if (status === 'NO_RELATIONS') {
    return {
      type: 'info',
      title: 'Связей не найдено',
      message: `Для ${displayName} нет прямых связей по текущим фильтрам.`,
    }
  }
  if (status === 'ALREADY_VISIBLE') {
    return {
      type: 'info',
      title: 'Все соседи уже показаны',
      message: `Прямые связи ${displayName} уже находятся на карте.`,
    }
  }
  if (status === 'UNREACHABLE') {
    return {
      type: 'info',
      title: 'Сервис больше не доступен',
      message: `${displayName} исчез из текущей ветки до завершения раскрытия.`,
    }
  }
  if (status === 'MISSING') {
    return {
      type: 'error',
      title: 'Не удалось проверить соседей',
      message: `Ответ для ${displayName} не был получен. Остальная карта сохранена.`,
    }
  }
  return {
    type: 'success',
    title: `Ветка ${displayName} раскрыта`,
    message: addedNodes > 0 || addedEdges > 0
      ? [
          addedNodes > 0
            ? formatCount(addedNodes, ['новый сервис', 'новых сервиса', 'новых сервисов'])
            : '',
          addedEdges > 0
            ? formatCount(addedEdges, ['новая связь', 'новые связи', 'новых связей'])
            : '',
        ].filter(Boolean).join(' · ')
      : 'Новые элементы скрыты текущими настройками карты.',
  }
}

function collapseNotice(
  displayName: string,
  removedNodes: number,
  removedEdges: number,
): MapNoticeState {
  return {
    type: 'success',
    title: `Ветка ${displayName} свернута`,
    message: removedNodes > 0 || removedEdges > 0
      ? [
          removedNodes > 0
            ? formatCount(removedNodes, ['убран сервис', 'убраны сервиса', 'убрано сервисов'])
            : '',
          removedEdges > 0
            ? formatCount(removedEdges, ['убрана связь', 'убраны связи', 'убрано связей'])
            : '',
        ].filter(Boolean).join(' · ')
      : 'Общие элементы остались на карте через другие раскрытые ветки.',
  }
}

function asError(value: unknown) {
  return value instanceof Error ? value : new Error(String(value))
}

function inRange(value: number, min: number, max: number) {
  return value >= min && value <= max
}
