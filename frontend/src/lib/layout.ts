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
  const addParent = (childId: string, parentId: string) => {
    const parents = parentsById.get(childId)
    if (parents && !parents.includes(parentId)) parents.push(parentId)
  }
  edges.forEach((edge) => {
    const source = nodesById.get(edge.source)
    const target = nodesById.get(edge.target)
    if (!source || !target) return
    if (source.level + 1 === target.level) {
      addParent(target.id, source.id)
    } else if (target.level + 1 === source.level) {
      addParent(source.id, target.id)
    }
  })
  parentsById.forEach((parents) => parents.sort((left, right) => left.localeCompare(right)))

  const candidateChildCountById = new Map(nodes.map((node) => [node.id, 0]))
  parentsById.forEach((parents) => {
    parents.forEach((parentId) => candidateChildCountById.set(
      parentId,
      (candidateChildCountById.get(parentId) ?? 0) + 1,
    ))
  })

  const primaryParentById = new Map<string, string>()
  const primaryChildrenById = new Map(nodes.map((node) => [node.id, [] as string[]]))
  nodes
    .filter((node) => node.level > 0)
    .sort((left, right) => left.level - right.level || left.id.localeCompare(right.id))
    .forEach((node) => {
      const primaryParent = parentsById.get(node.id)?.slice().sort((left, right) => (
        (candidateChildCountById.get(right) ?? 0) - (candidateChildCountById.get(left) ?? 0)
        || left.localeCompare(right)
      ))[0]
      if (!primaryParent) return
      primaryParentById.set(node.id, primaryParent)
      primaryChildrenById.get(primaryParent)?.push(node.id)
    })
  primaryChildrenById.forEach((children) => children.sort((left, right) => left.localeCompare(right)))

  const branchRoots = selectDenseBranchRoots(
    root.id,
    nodes,
    primaryParentById,
    primaryChildrenById,
  )
  const branchRootByDescendant = mapBranchDescendants(
    branchRoots,
    primaryChildrenById,
  )

  const angles = new Map<string, number>([[root.id, ROOT_ANGLE]])

  let previousRadius = 0
  let previousExtent = root ? nodeExtent(root) : 0
  ;[...levels.entries()]
    .filter(([level]) => level > 0)
    .sort(([left], [right]) => left - right)
    .forEach(([level, items]) => {
      const globalItems = items.filter((node) => !branchRootByDescendant.has(node.id))
      if (!globalItems.length) return
      const currentExtent = Math.max(...globalItems.map(nodeExtent))
      const ringClearanceRadius = previousRadius + previousExtent + currentExtent + RING_GAP
      if (level === 1 && globalItems.length > DENSE_FIRST_LEVEL_THRESHOLD) {
        const orbitCount = Math.ceil(globalItems.length / MAX_FIRST_LEVEL_NODES_PER_ORBIT)
        const largestOrbitSize = Math.ceil(globalItems.length / orbitCount)
        const firstOrbitRadius = Math.max(
          ringClearanceRadius,
          peerClearanceRadius(largestOrbitSize, currentExtent),
        )
        const orbitSpacing = currentExtent * 2 + RING_GAP
        const orbitItems = Array.from({ length: orbitCount }, () => [] as LayoutNodeInput[])
        globalItems.forEach((node, index) => orbitItems[index % orbitCount].push(node))

        orbitItems.forEach((nodesOnOrbit, orbitIndex) => {
          const radius = firstOrbitRadius + orbitSpacing * orbitIndex
          const angleOffset = orbitIndex % 2 === 0
            ? 0
            : Math.PI / Math.max(1, largestOrbitSize)
          nodesOnOrbit.forEach((node, index) => {
            const angle = normalizeAngle(
              ROOT_ANGLE + angleOffset + TAU * index / largestOrbitSize,
            )
            angles.set(node.id, angle)
            positions[node.id] = {
              x: Math.cos(angle) * radius - node.width / 2,
              y: Math.sin(angle) * radius - node.height / 2,
            }
          })
        })

        previousRadius = firstOrbitRadius + orbitSpacing * (orbitCount - 1)
        previousExtent = currentExtent
        return
      }

      const requiredPeerRadius = globalItems.length <= 1
        ? 0
        : peerClearanceRadius(globalItems.length, currentExtent)
      const radius = Math.max(ringClearanceRadius, requiredPeerRadius)
      const minimumSeparation = globalItems.length <= 1
        ? 0
        : 2 * Math.asin(Math.min(
            0.99,
            (currentExtent * 2 + PEER_GAP) / (2 * radius),
          ))
      const desiredAngles = new Map(globalItems.map((node) => {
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
        const siblingIndex = primarySiblings.indexOf(node.id)
        const siblingOffset = primarySiblings.length <= 1 || siblingIndex < 0
          ? 0
          : (
              siblingIndex - (primarySiblings.length - 1) / 2
            ) * childFanStep(primarySiblings.length, minimumSeparation)
        const inheritedAngle = inheritedParentAngle === undefined
          ? ROOT_ANGLE
          : inheritedParentAngle + siblingOffset
        let desired = inheritedAngle
        if (parentAngles.length === 1 && primarySiblings.length === 1 && inheritedParentAngle !== undefined) {
          desired = inheritedParentAngle
        } else if (parentAngles.length) {
          desired = circularMean(
            [
              ...parentAngles,
              { angle: inheritedAngle, weight: 1.5 },
            ],
            inheritedAngle,
          )
        }
        return [node.id, desired]
      }))
      const ringAngles = placeRingAngles(globalItems, desiredAngles, minimumSeparation)
      globalItems.forEach((node) => {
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

  placeDenseBranches({
    root,
    nodes,
    positions,
    angles,
    branchRoots,
    branchRootByDescendant,
    primaryParentById,
    primaryChildrenById,
  })
  return positions
}

function selectDenseBranchRoots(
  rootId: string,
  nodes: LayoutNodeInput[],
  primaryParentById: Map<string, string>,
  primaryChildrenById: Map<string, string[]>,
) {
  const candidates = nodes
    .filter((node) => (
      node.id !== rootId
      && (primaryChildrenById.get(node.id)?.length ?? 0) >= DENSE_BRANCH_THRESHOLD
    ))
    .sort((left, right) => left.level - right.level || left.id.localeCompare(right.id))
  const selected = new Set<string>()
  return candidates.filter((node) => {
    let ancestorId = primaryParentById.get(node.id)
    while (ancestorId) {
      if (selected.has(ancestorId)) return false
      ancestorId = primaryParentById.get(ancestorId)
    }
    selected.add(node.id)
    return true
  })
}

function mapBranchDescendants(
  branchRoots: LayoutNodeInput[],
  primaryChildrenById: Map<string, string[]>,
) {
  const result = new Map<string, string>()
  branchRoots.forEach((branchRoot) => {
    const pending = [...(primaryChildrenById.get(branchRoot.id) ?? [])]
    while (pending.length) {
      const nodeId = pending.shift()
      if (!nodeId || result.has(nodeId)) continue
      result.set(nodeId, branchRoot.id)
      pending.push(...(primaryChildrenById.get(nodeId) ?? []))
    }
  })
  return result
}

function placeDenseBranches({
  root,
  nodes,
  positions,
  angles,
  branchRoots,
  branchRootByDescendant,
  primaryParentById,
  primaryChildrenById,
}: {
  root: LayoutNodeInput
  nodes: LayoutNodeInput[]
  positions: LayoutResponse['positions']
  angles: Map<string, number>
  branchRoots: LayoutNodeInput[]
  branchRootByDescendant: Map<string, string>
  primaryParentById: Map<string, string>
  primaryChildrenById: Map<string, string[]>
}) {
  if (!branchRoots.length) return

  const nodesById = new Map(nodes.map((node) => [node.id, node]))
  const branchLayouts = new Map(branchRoots.map((branchRoot) => {
    const descendants = nodes.filter(
      (node) => branchRootByDescendant.get(node.id) === branchRoot.id,
    )
    return [
      branchRoot.id,
      localBranchLayout(
        branchRoot,
        descendants,
        primaryParentById,
        primaryChildrenById,
      ),
    ] as const
  }))
  const branchRootIds = new Set(branchRoots.map((node) => node.id))
  const baseExtent = nodes.reduce((largest, node) => {
    if (branchRootByDescendant.has(node.id) || branchRootIds.has(node.id)) return largest
    const position = positions[node.id]
    if (!position) return largest
    const centerX = position.x + node.width / 2
    const centerY = position.y + node.height / 2
    return Math.max(largest, Math.hypot(centerX, centerY) + nodeExtent(node))
  }, nodeExtent(root))
  const largestBranchExtent = Math.max(
    ...[...branchLayouts.values()].map((layout) => layout.extent),
  )
  const centerRadius = Math.max(
    baseExtent + BRANCH_CLUSTER_GAP + largestBranchExtent,
    peerClearanceRadius(branchRoots.length, largestBranchExtent),
  )
  const minimumSeparation = branchRoots.length <= 1
    ? 0
    : 2 * Math.asin(Math.min(
        0.99,
        (largestBranchExtent * 2 + BRANCH_CLUSTER_GAP) / (2 * centerRadius),
      ))
  const desiredAngles = new Map(branchRoots.map((node) => [
    node.id,
    angles.get(node.id) ?? ROOT_ANGLE,
  ]))
  const branchAngles = placeRingAngles(
    branchRoots,
    desiredAngles,
    minimumSeparation,
  )

  branchRoots.forEach((branchRoot) => {
    const angle = branchAngles.get(branchRoot.id) ?? ROOT_ANGLE
    const center = {
      x: Math.cos(angle) * centerRadius,
      y: Math.sin(angle) * centerRadius,
    }
    positions[branchRoot.id] = {
      x: center.x - branchRoot.width / 2,
      y: center.y - branchRoot.height / 2,
    }
    const branchLayout = branchLayouts.get(branchRoot.id)
    branchLayout?.centers.forEach((relativeCenter, nodeId) => {
      const node = nodesById.get(nodeId)
      if (!node) return
      const rotated = rotate(relativeCenter, angle)
      positions[nodeId] = {
        x: center.x + rotated.x - node.width / 2,
        y: center.y + rotated.y - node.height / 2,
      }
    })
  })
}

function localBranchLayout(
  branchRoot: LayoutNodeInput,
  descendants: LayoutNodeInput[],
  primaryParentById: Map<string, string>,
  primaryChildrenById: Map<string, string[]>,
) {
  const depths = new Map<string, number>()
  const pending = (primaryChildrenById.get(branchRoot.id) ?? [])
    .map((id) => ({ id, depth: 1 }))
  while (pending.length) {
    const current = pending.shift()
    if (!current || depths.has(current.id)) continue
    depths.set(current.id, current.depth)
    pending.push(...(primaryChildrenById.get(current.id) ?? []).map((id) => ({
      id,
      depth: current.depth + 1,
    })))
  }
  const levels = new Map<number, LayoutNodeInput[]>()
  descendants.forEach((node) => {
    const depth = depths.get(node.id)
    if (!depth) return
    levels.set(depth, [...(levels.get(depth) ?? []), node])
  })
  levels.forEach((items) => items.sort((left, right) => left.id.localeCompare(right.id)))

  const centers = new Map<string, { x: number; y: number }>()
  const localAngles = new Map<string, number>([[branchRoot.id, 0]])
  let previousRadius = 0
  let previousExtent = nodeExtent(branchRoot)
  ;[...levels.entries()]
    .sort(([left], [right]) => left - right)
    .forEach(([depth, items]) => {
      const currentExtent = Math.max(...items.map(nodeExtent))
      const ringClearanceRadius = previousRadius
        + previousExtent
        + currentExtent
        + LOCAL_BRANCH_RING_GAP
      if (depth === 1 && items.length > DENSE_BRANCH_THRESHOLD) {
        const orbitCount = Math.ceil(items.length / MAX_BRANCH_NODES_PER_ORBIT)
        const orbitItems = Array.from({ length: orbitCount }, () => [] as LayoutNodeInput[])
        items.forEach((node, index) => orbitItems[index % orbitCount].push(node))
        const largestOrbitSize = Math.max(...orbitItems.map((orbit) => orbit.length))
        const firstOrbitRadius = Math.max(
          ringClearanceRadius,
          arcClearanceRadius(largestOrbitSize, currentExtent, LOCAL_BRANCH_ARC_SPAN),
        )
        const orbitSpacing = currentExtent * 2 + LOCAL_BRANCH_RING_GAP
        orbitItems.forEach((nodesOnOrbit, orbitIndex) => {
          const radius = firstOrbitRadius + orbitIndex * orbitSpacing
          const step = LOCAL_BRANCH_ARC_SPAN / nodesOnOrbit.length
          nodesOnOrbit.forEach((node, index) => {
            const stagger = orbitIndex % 2 === 0 ? 0 : 0.5
            const slot = (index + 0.5 + stagger) % nodesOnOrbit.length
            const angle = -LOCAL_BRANCH_ARC_SPAN / 2 + step * slot
            localAngles.set(node.id, angle)
            centers.set(node.id, {
              x: Math.cos(angle) * radius,
              y: Math.sin(angle) * radius,
            })
          })
        })
        previousRadius = firstOrbitRadius + orbitSpacing * (orbitCount - 1)
        previousExtent = currentExtent
        return
      }

      const radius = Math.max(
        ringClearanceRadius,
        peerClearanceRadius(items.length, currentExtent),
      )
      const minimumSeparation = items.length <= 1
        ? 0
        : 2 * Math.asin(Math.min(
            0.99,
            (currentExtent * 2 + PEER_GAP) / (2 * radius),
          ))
      const desiredAngles = new Map(items.map((node) => {
        const parentId = primaryParentById.get(node.id) ?? branchRoot.id
        return [node.id, localAngles.get(parentId) ?? 0]
      }))
      const placedAngles = placeRingAngles(items, desiredAngles, minimumSeparation)
      items.forEach((node) => {
        const angle = placedAngles.get(node.id) ?? 0
        localAngles.set(node.id, angle)
        centers.set(node.id, {
          x: Math.cos(angle) * radius,
          y: Math.sin(angle) * radius,
        })
      })
      previousRadius = radius
      previousExtent = currentExtent
    })

  const extent = descendants.reduce((largest, node) => {
    const center = centers.get(node.id)
    return center
      ? Math.max(largest, Math.hypot(center.x, center.y) + nodeExtent(node))
      : largest
  }, nodeExtent(branchRoot))
  return { centers, extent }
}

function arcClearanceRadius(itemCount: number, extent: number, span: number) {
  if (itemCount <= 1) return 0
  const step = span / itemCount
  return (extent * 2 + PEER_GAP) / (2 * Math.sin(step / 2))
}

function rotate(point: { x: number; y: number }, angle: number) {
  return {
    x: point.x * Math.cos(angle) - point.y * Math.sin(angle),
    y: point.x * Math.sin(angle) + point.y * Math.cos(angle),
  }
}

function peerClearanceRadius(itemCount: number, extent: number) {
  if (itemCount <= 1) return 0
  return (extent * 2 + PEER_GAP) / (2 * Math.sin(Math.PI / itemCount))
}

function childFanStep(itemCount: number, minimumSeparation: number) {
  if (itemCount <= 1) return 0
  return Math.max(
    minimumSeparation,
    Math.min(MAX_CHILD_FAN_SPAN / (itemCount - 1), minimumSeparation * 1.25),
  )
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
const RING_GAP = 96
const PEER_GAP = 48
const DENSE_FIRST_LEVEL_THRESHOLD = 24
const MAX_FIRST_LEVEL_NODES_PER_ORBIT = 18
const MAX_CHILD_FAN_SPAN = Math.PI / 2
const DENSE_BRANCH_THRESHOLD = 12
const MAX_BRANCH_NODES_PER_ORBIT = 18
const LOCAL_BRANCH_ARC_SPAN = Math.PI * 5 / 3
const LOCAL_BRANCH_RING_GAP = 72
const BRANCH_CLUSTER_GAP = 180
