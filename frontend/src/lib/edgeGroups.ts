import type { GraphEdge, RelationProtocol } from '../types/api'

const protocolOrder: RelationProtocol[] = [
  'REST',
  'KAFKA',
  'RABBITMQ',
  'MESSAGING',
  'UNKNOWN',
]

export const DENSE_NODE_EDGE_THRESHOLD = 9

export interface VisualEdgeDirection {
  source: string
  target: string
  relationIds: string[]
  protocols: RelationProtocol[]
  restOperationCount: number
}

export interface VisualEdgeGroup {
  id: string
  source: string
  target: string
  relationIds: string[]
  protocols: RelationProtocol[]
  directions: VisualEdgeDirection[]
  relations: GraphEdge[]
}

export function groupGraphEdges(edges: GraphEdge[]): VisualEdgeGroup[] {
  const groups = new Map<string, GraphEdge[]>()

  edges.forEach((edge) => {
    const key = unorderedPairKey(edge.source, edge.target)
    groups.set(key, [...(groups.get(key) ?? []), edge])
  })

  return [...groups.values()]
    .map(buildVisualGroup)
    .sort((left, right) => left.id.localeCompare(right.id))
}

export function denseVisualEdgeIds(
  groups: VisualEdgeGroup[],
  threshold = DENSE_NODE_EDGE_THRESHOLD,
) {
  const degrees = new Map<string, number>()
  groups.forEach((group) => {
    degrees.set(group.source, (degrees.get(group.source) ?? 0) + 1)
    if (group.target !== group.source) {
      degrees.set(group.target, (degrees.get(group.target) ?? 0) + 1)
    }
  })

  return new Set(
    groups
      .filter((group) => (
        (degrees.get(group.source) ?? 0) >= threshold ||
        (degrees.get(group.target) ?? 0) >= threshold
      ))
      .map((group) => group.id),
  )
}

function buildVisualGroup(relations: GraphEdge[]): VisualEdgeGroup {
  const sortedRelations = relations.slice().sort((left, right) => left.id.localeCompare(right.id))
  const endpoints = [sortedRelations[0].source, sortedRelations[0].target].sort()
  const source = endpoints[0]
  const target = endpoints[1]
  const directions = new Map<string, GraphEdge[]>()

  sortedRelations.forEach((relation) => {
    const key = `${relation.source}\u0000${relation.target}`
    directions.set(key, [...(directions.get(key) ?? []), relation])
  })

  return {
    id: `pair:${encodeURIComponent(source)}::${encodeURIComponent(target)}`,
    source,
    target,
    relationIds: sortedRelations.map((relation) => relation.id),
    protocols: uniqueProtocols(sortedRelations.flatMap((relation) => relation.protocols)),
    directions: [...directions.values()]
      .map((items) => ({
        source: items[0].source,
        target: items[0].target,
        relationIds: items.map((item) => item.id).sort(),
        protocols: uniqueProtocols(items.flatMap((item) => item.protocols)),
        restOperationCount: items.reduce((total, item) => total + item.summary.restIntegrationCount, 0),
      }))
      .sort((left, right) => (
        `${left.source}\u0000${left.target}`.localeCompare(`${right.source}\u0000${right.target}`)
      )),
    relations: sortedRelations,
  }
}

function uniqueProtocols(protocols: RelationProtocol[]) {
  const values = new Set(protocols)
  return protocolOrder.filter((protocol) => values.has(protocol))
}

function unorderedPairKey(source: string, target: string) {
  return [source, target].sort().join('\u0000')
}
