import type { GraphDirection, LayoutMode } from '../types/api'

export interface LayoutNodeInput {
  id: string
  level: number
  width: number
  height: number
}

export interface LayoutEdgeInput {
  id: string
  source: string
  target: string
}

export interface LayoutRequest {
  requestId: number
  mode: LayoutMode
  direction: GraphDirection
  nodes: LayoutNodeInput[]
  edges: LayoutEdgeInput[]
}

export interface LayoutResponse {
  requestId: number
  positions: Record<string, { x: number; y: number }>
  warning?: string
  error?: string
}

export function radialLayout(
  nodes: LayoutNodeInput[],
  edges: LayoutEdgeInput[],
): LayoutResponse['positions'] {
  const levels = new Map<number, LayoutNodeInput[]>()
  nodes.forEach((node) => levels.set(node.level, [...(levels.get(node.level) ?? []), node]))
  levels.forEach((items) => items.sort((left, right) => left.id.localeCompare(right.id)))

  const positions: LayoutResponse['positions'] = {}
  const root = levels.get(0)?.[0]
  if (root) positions[root.id] = { x: -root.width / 2, y: -root.height / 2 }
  if (!root) return positions

  const nodesById = new Map(nodes.map((node) => [node.id, node]))
  const parentsById = new Map(nodes.map((node) => [node.id, [] as string[]]))
  edges.forEach((edge) => {
    const source = nodesById.get(edge.source)
    const target = nodesById.get(edge.target)
    if (!source || !target) return
    if (source.level + 1 === target.level) {
      parentsById.get(target.id)?.push(source.id)
    } else if (target.level + 1 === source.level) {
      parentsById.get(source.id)?.push(target.id)
    }
  })
  parentsById.forEach((parents) => parents.sort((left, right) => left.localeCompare(right)))

  const primaryParentById = new Map<string, string>()
  const primaryChildrenById = new Map(nodes.map((node) => [node.id, [] as string[]]))
  nodes
    .filter((node) => node.level > 0)
    .sort((left, right) => left.level - right.level || left.id.localeCompare(right.id))
    .forEach((node) => {
      const primaryParent = parentsById.get(node.id)?.[0]
      if (!primaryParent) return
      primaryParentById.set(node.id, primaryParent)
      primaryChildrenById.get(primaryParent)?.push(node.id)
    })
  primaryChildrenById.forEach((children) => children.sort((left, right) => left.localeCompare(right)))

  const subtreeWeights = primarySubtreeWeights(nodes, primaryChildrenById)
  const sectors = primarySectors(root.id, primaryChildrenById, subtreeWeights)
  const angles = new Map<string, number>([[root.id, ROOT_ANGLE]])

  let previousRadius = 0
  let previousExtent = root ? nodeExtent(root) : 0
  ;[...levels.entries()]
    .filter(([level]) => level > 0)
    .sort(([left], [right]) => left - right)
    .forEach(([, items]) => {
      const currentExtent = Math.max(...items.map(nodeExtent))
      const ringClearanceRadius = previousRadius + previousExtent + currentExtent + RING_GAP
      const peerClearanceRadius = items.length <= 1
        ? 0
        : (currentExtent * 2 + PEER_GAP) / (2 * Math.sin(Math.PI / items.length))
      const radius = Math.max(ringClearanceRadius, peerClearanceRadius)
      const minimumSeparation = items.length <= 1
        ? 0
        : 2 * Math.asin(Math.min(
            0.99,
            (currentExtent * 2 + PEER_GAP) / (2 * radius),
          ))
      const desiredAngles = new Map(items.map((node) => {
        const parentIds = parentsById.get(node.id) ?? []
        const primaryParentId = primaryParentById.get(node.id)
        const parentAngles = parentIds.flatMap((parentId) => {
          const angle = angles.get(parentId)
          return angle === undefined
            ? []
            : [{ angle, weight: parentId === primaryParentId ? 2 : 1 }]
        })
        const primarySiblings = primaryParentId
          ? primaryChildrenById.get(primaryParentId) ?? []
          : []
        const inheritedParentAngle = primaryParentId
          ? angles.get(primaryParentId)
          : undefined
        const sector = sectors.get(node.id)
        let desired = sector?.center ?? ROOT_ANGLE
        if (parentAngles.length === 1 && primarySiblings.length === 1 && inheritedParentAngle !== undefined) {
          desired = inheritedParentAngle
        } else if (parentAngles.length) {
          desired = circularMean(
            sector
              ? [...parentAngles, { angle: sector.center, weight: 0.75 }]
              : parentAngles,
            inheritedParentAngle ?? sector?.center ?? ROOT_ANGLE,
          )
        }
        return [node.id, desired]
      }))
      const ringAngles = placeRingAngles(items, desiredAngles, minimumSeparation)
      items.forEach((node) => {
        const angle = ringAngles.get(node.id) ?? desiredAngles.get(node.id) ?? ROOT_ANGLE
        angles.set(node.id, angle)
        positions[node.id] = {
          x: Math.cos(angle) * radius - node.width / 2,
          y: Math.sin(angle) * radius - node.height / 2,
        }
      })
      previousRadius = radius
      previousExtent = currentExtent
    })
  return positions
}

interface PolarSector {
  center: number
  span: number
}

function primarySubtreeWeights(
  nodes: LayoutNodeInput[],
  primaryChildrenById: Map<string, string[]>,
) {
  const weights = new Map<string, number>()
  nodes
    .slice()
    .sort((left, right) => right.level - left.level || left.id.localeCompare(right.id))
    .forEach((node) => {
      const children = primaryChildrenById.get(node.id) ?? []
      weights.set(
        node.id,
        Math.max(1, children.reduce((sum, childId) => sum + (weights.get(childId) ?? 1), 0)),
      )
    })
  return weights
}

function primarySectors(
  rootId: string,
  primaryChildrenById: Map<string, string[]>,
  subtreeWeights: Map<string, number>,
) {
  const sectors = new Map<string, PolarSector>()
  const allocate = (parentId: string, parentSector: PolarSector, root = false) => {
    const children = primaryChildrenById.get(parentId) ?? []
    if (!children.length) return
    if (children.length === 1) {
      const childSector = {
        center: root ? ROOT_ANGLE : parentSector.center,
        span: parentSector.span,
      }
      sectors.set(children[0], childSector)
      allocate(children[0], childSector)
      return
    }

    const totalWeight = children.reduce(
      (sum, childId) => sum + (subtreeWeights.get(childId) ?? 1),
      0,
    )
    let cursor = parentSector.center - parentSector.span / 2
    children.forEach((childId) => {
      const span = parentSector.span * (subtreeWeights.get(childId) ?? 1) / totalWeight
      const childSector = { center: cursor + span / 2, span }
      sectors.set(childId, childSector)
      cursor += span
      allocate(childId, childSector)
    })
  }
  allocate(rootId, { center: ROOT_SECTOR_CENTER, span: TAU }, true)
  return sectors
}

function placeRingAngles(
  nodes: LayoutNodeInput[],
  desiredAngles: Map<string, number>,
  minimumSeparation: number,
) {
  if (nodes.length === 1) {
    return new Map([[nodes[0].id, normalizeAngle(desiredAngles.get(nodes[0].id) ?? ROOT_ANGLE)]])
  }
  const ordered = nodes
    .map((node) => ({
      id: node.id,
      angle: normalizePositive(desiredAngles.get(node.id) ?? ROOT_ANGLE),
    }))
    .sort((left, right) => left.angle - right.angle || left.id.localeCompare(right.id))
  let largestGapIndex = 0
  let largestGap = Number.NEGATIVE_INFINITY
  ordered.forEach((entry, index) => {
    const next = ordered[(index + 1) % ordered.length]
    const gap = (index === ordered.length - 1 ? next.angle + TAU : next.angle) - entry.angle
    if (gap > largestGap) {
      largestGap = gap
      largestGapIndex = index
    }
  })
  const startIndex = (largestGapIndex + 1) % ordered.length
  const unwrapped: Array<{ id: string; angle: number }> = []
  for (let offset = 0; offset < ordered.length; offset += 1) {
    const entry = ordered[(startIndex + offset) % ordered.length]
    let angle = entry.angle
    while (offset > 0 && angle < unwrapped[offset - 1].angle) angle += TAU
    unwrapped.push({ id: entry.id, angle })
  }
  const placed = unwrapped.map((entry, index) => ({
    ...entry,
    placed: index === 0
      ? entry.angle
      : Math.max(entry.angle, 0),
  }))
  for (let index = 1; index < placed.length; index += 1) {
    placed[index].placed = Math.max(
      placed[index].angle,
      placed[index - 1].placed + minimumSeparation,
    )
  }
  if (placed[placed.length - 1].placed - placed[0].placed > TAU - minimumSeparation) {
    const step = TAU / placed.length
    return new Map(placed.map((entry, index) => [
      entry.id,
      normalizeAngle(placed[0].angle + step * index),
    ]))
  }
  const shift = placed.reduce(
    (sum, entry) => sum + entry.angle - entry.placed,
    0,
  ) / placed.length
  return new Map(placed.map((entry) => [
    entry.id,
    normalizeAngle(entry.placed + shift),
  ]))
}

function circularMean(
  values: Array<{ angle: number; weight: number }>,
  fallback: number,
) {
  const vector = values.reduce(
    (result, value) => ({
      x: result.x + Math.cos(value.angle) * value.weight,
      y: result.y + Math.sin(value.angle) * value.weight,
    }),
    { x: 0, y: 0 },
  )
  return Math.hypot(vector.x, vector.y) < 0.0001
    ? fallback
    : Math.atan2(vector.y, vector.x)
}

function normalizePositive(angle: number) {
  const normalized = angle % TAU
  return normalized < 0 ? normalized + TAU : normalized
}

function normalizeAngle(angle: number) {
  const positive = normalizePositive(angle)
  return positive > Math.PI ? positive - TAU : positive
}

function nodeExtent(node: LayoutNodeInput): number {
  return Math.hypot(node.width, node.height) / 2
}

const TAU = Math.PI * 2
const ROOT_ANGLE = -Math.PI / 2
const ROOT_SECTOR_CENTER = Math.PI / 4
const RING_GAP = 96
const PEER_GAP = 48
