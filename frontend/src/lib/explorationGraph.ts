import type { GraphResponse } from '../types/api'

export type ExpansionContributionStatus =
  | 'ADDED'
  | 'ALREADY_VISIBLE'
  | 'NO_RELATIONS'
  | 'UNREACHABLE'
  | 'MISSING'

export interface ExpansionContribution {
  serviceId: string
  status: ExpansionContributionStatus
  addedNodeIds: string[]
  addedEdgeIds: string[]
}

export interface ExplorationAnalysis {
  graph?: GraphResponse
  acceptedExpansionIds: string[]
  contributions: Record<string, ExpansionContribution>
}

export function parseExpandedServiceIds(value: string | null, root: string) {
  return [...new Set(
    (value ?? '')
      .split(',')
      .map((item) => item.trim())
      .filter((item) => item && item !== root),
  )]
}

export function mergeExplorationGraphs(
  root: string,
  responses: GraphResponse[],
): GraphResponse | undefined {
  const primary = responses.find((response) => response.rootServiceId === root)
  if (!primary) return undefined

  const nodesById = new Map(
    responses.flatMap((response) => response.nodes).map((node) => [node.id, node]),
  )
  const edgesById = new Map(
    responses.flatMap((response) => response.edges).map((edge) => [edge.id, edge]),
  )
  const edges = [...edgesById.values()].sort((left, right) => left.id.localeCompare(right.id))
  const levels = graphLevels(root, [...nodesById.keys()], edges)
  const warnings = uniqueBy(
    responses.flatMap((response) => response.warnings),
    (warning) => [
      warning.code,
      warning.serviceId ?? '',
      warning.source?.relativeFilePath ?? '',
      warning.source?.yamlPath ?? '',
      warning.message,
    ].join('|'),
  )

  return {
    ...primary,
    rootServiceId: root,
    nodes: [...nodesById.values()]
      .map((node) => ({ ...node, level: levels.get(node.id) ?? node.level }))
      .sort((left, right) => left.level - right.level || left.id.localeCompare(right.id)),
    edges,
    warnings,
  }
}

export function analyzeExplorationGraph(
  root: string,
  responses: GraphResponse[],
  expandedServiceIds: string[],
): ExplorationAnalysis {
  const primary = responses.find((response) => response.rootServiceId === root)
  if (!primary) {
    return {
      graph: undefined,
      acceptedExpansionIds: [],
      contributions: {},
    }
  }

  const acceptedResponses = [primary]
  const acceptedExpansionIds: string[] = []
  const contributions: Record<string, ExpansionContribution> = {}
  let graph = mergeExplorationGraphs(root, acceptedResponses)

  expandedServiceIds.forEach((serviceId) => {
    const response = responses.find((candidate) => candidate.rootServiceId === serviceId)
    if (!response) {
      contributions[serviceId] = contribution(serviceId, 'MISSING')
      return
    }
    if (!graph?.nodes.some((node) => node.id === serviceId)) {
      contributions[serviceId] = contribution(serviceId, 'UNREACHABLE')
      return
    }

    const candidate = mergeExplorationGraphs(root, [...acceptedResponses, response])
    if (!candidate || !graph) {
      contributions[serviceId] = contribution(serviceId, 'MISSING')
      return
    }
    const currentNodeIds = new Set(graph.nodes.map((node) => node.id))
    const currentEdgeIds = new Set(graph.edges.map((edge) => edge.id))
    const addedNodeIds = candidate.nodes
      .filter((node) => !currentNodeIds.has(node.id))
      .map((node) => node.id)
    const addedEdgeIds = candidate.edges
      .filter((edge) => !currentEdgeIds.has(edge.id))
      .map((edge) => edge.id)

    if (addedNodeIds.length === 0 && addedEdgeIds.length === 0) {
      contributions[serviceId] = contribution(
        serviceId,
        response.edges.length === 0 ? 'NO_RELATIONS' : 'ALREADY_VISIBLE',
      )
      return
    }

    acceptedResponses.push(response)
    acceptedExpansionIds.push(serviceId)
    contributions[serviceId] = {
      serviceId,
      status: 'ADDED',
      addedNodeIds,
      addedEdgeIds,
    }
    graph = candidate
  })

  return { graph, acceptedExpansionIds, contributions }
}

function contribution(
  serviceId: string,
  status: Exclude<ExpansionContributionStatus, 'ADDED'>,
): ExpansionContribution {
  return {
    serviceId,
    status,
    addedNodeIds: [],
    addedEdgeIds: [],
  }
}

function graphLevels(
  root: string,
  nodeIds: string[],
  edges: GraphResponse['edges'],
) {
  const adjacency = new Map(nodeIds.map((id) => [id, new Set<string>()]))
  edges.forEach((edge) => {
    adjacency.get(edge.source)?.add(edge.target)
    adjacency.get(edge.target)?.add(edge.source)
  })

  const levels = new Map<string, number>()
  if (!adjacency.has(root)) return levels
  levels.set(root, 0)
  const queue = [root]
  for (let index = 0; index < queue.length; index += 1) {
    const current = queue[index]
    const nextLevel = (levels.get(current) ?? 0) + 1
    adjacency.get(current)?.forEach((neighbor) => {
      if (levels.has(neighbor)) return
      levels.set(neighbor, nextLevel)
      queue.push(neighbor)
    })
  }
  return levels
}

function uniqueBy<T>(values: T[], key: (value: T) => string) {
  const seen = new Set<string>()
  return values.filter((value) => {
    const valueKey = key(value)
    if (seen.has(valueKey)) return false
    seen.add(valueKey)
    return true
  })
}
