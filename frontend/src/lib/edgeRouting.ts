export interface EdgeRoutingNode {
  id: string
  x: number
  y: number
  width: number
  height: number
}

export interface EdgeRoutingEdge {
  id: string
  source: string
  target: string
}

interface Point {
  x: number
  y: number
}

interface Rectangle {
  left: number
  right: number
  top: number
  bottom: number
}

interface AcceptedRoute {
  edge: EdgeRoutingEdge
  points: Point[]
}

export function calculateEdgeRouteOffsets(
  nodes: EdgeRoutingNode[],
  edges: EdgeRoutingEdge[],
) {
  const nodesById = new Map(nodes.map((node) => [node.id, node]))
  const graphCenter = nodes.length
    ? {
        x: nodes.reduce((sum, node) => sum + node.x + node.width / 2, 0) / nodes.length,
        y: nodes.reduce((sum, node) => sum + node.y + node.height / 2, 0) / nodes.length,
      }
    : { x: 0, y: 0 }
  const acceptedRoutes: AcceptedRoute[] = []
  const offsets: Record<string, number> = {}

  edges
    .slice()
    .sort((left, right) => left.id.localeCompare(right.id))
    .forEach((edge) => {
      const source = nodesById.get(edge.source)
      const target = nodesById.get(edge.target)
      if (!source || !target || source.id === target.id) {
        offsets[edge.id] = 0
        return
      }
      const start = nodeIntersection(source, target)
      const end = nodeIntersection(target, source)
      const obstacles = nodes
        .filter((node) => node.id !== source.id && node.id !== target.id)
        .map((node) => expandedRectangle(node, NODE_CLEARANCE))
      const outwardSign = preferredOutwardSign(start, end, graphCenter, edge.id)
      const candidates = candidateOffsets(outwardSign)
      let best = {
        offset: 0,
        points: sampleOffsetCurve(start, end, 0),
        score: Number.POSITIVE_INFINITY,
      }

      candidates.forEach((offset) => {
        const points = sampleOffsetCurve(start, end, offset)
        const obstacleHits = obstacles.filter((rectangle) => (
          curveIntersectsRectangle(points, rectangle)
        )).length
        const edgeCrossings = acceptedRoutes.filter((accepted) => (
          !edgesShareEndpoint(edge, accepted.edge)
          && polylinesCross(points, accepted.points)
        )).length
        const inwardPenalty = offset !== 0 && Math.sign(offset) !== outwardSign ? 8 : 0
        const score = obstacleHits * 1_000_000
          + edgeCrossings * 10_000
          + Math.abs(offset)
          + inwardPenalty
        if (score < best.score) best = { offset, points, score }
      })

      offsets[edge.id] = best.offset
      acceptedRoutes.push({ edge, points: best.points })
    })

  return offsets
}

export function sampleOffsetCurve(
  start: Point,
  end: Point,
  offset: number,
  segments = 28,
) {
  const dx = end.x - start.x
  const dy = end.y - start.y
  const length = Math.hypot(dx, dy) || 1
  const normal = { x: -dy / length, y: dx / length }
  const firstControl = {
    x: start.x + dx * 0.28 + normal.x * offset,
    y: start.y + dy * 0.28 + normal.y * offset,
  }
  const secondControl = {
    x: start.x + dx * 0.72 + normal.x * offset,
    y: start.y + dy * 0.72 + normal.y * offset,
  }
  return Array.from({ length: segments + 1 }, (_, index) => {
    const time = index / segments
    const inverse = 1 - time
    return {
      x: inverse ** 3 * start.x
        + 3 * inverse ** 2 * time * firstControl.x
        + 3 * inverse * time ** 2 * secondControl.x
        + time ** 3 * end.x,
      y: inverse ** 3 * start.y
        + 3 * inverse ** 2 * time * firstControl.y
        + 3 * inverse * time ** 2 * secondControl.y
        + time ** 3 * end.y,
    }
  })
}

export function curveIntersectsNode(
  points: Point[],
  node: EdgeRoutingNode,
  clearance = NODE_CLEARANCE,
) {
  return curveIntersectsRectangle(points, expandedRectangle(node, clearance))
}

function candidateOffsets(outwardSign: number) {
  const offsets = [0]
  for (let lane = 1; lane <= MAX_ROUTE_LANES; lane += 1) {
    offsets.push(outwardSign * ROUTE_LANE_GAP * lane)
    offsets.push(-outwardSign * ROUTE_LANE_GAP * lane)
  }
  return offsets
}

function preferredOutwardSign(
  start: Point,
  end: Point,
  graphCenter: Point,
  edgeId: string,
) {
  const dx = end.x - start.x
  const dy = end.y - start.y
  const length = Math.hypot(dx, dy) || 1
  const normal = { x: -dy / length, y: dx / length }
  const midpoint = { x: (start.x + end.x) / 2, y: (start.y + end.y) / 2 }
  const outward = {
    x: midpoint.x - graphCenter.x,
    y: midpoint.y - graphCenter.y,
  }
  const dot = normal.x * outward.x + normal.y * outward.y
  if (Math.abs(dot) > 0.001) return Math.sign(dot)
  return stableHash(edgeId) % 2 === 0 ? 1 : -1
}

function nodeCenter(node: EdgeRoutingNode) {
  return {
    x: node.x + node.width / 2,
    y: node.y + node.height / 2,
  }
}

function nodeIntersection(node: EdgeRoutingNode, other: EdgeRoutingNode) {
  const center = nodeCenter(node)
  const otherCenter = nodeCenter(other)
  const dx = otherCenter.x - center.x
  const dy = otherCenter.y - center.y
  const boundaryRatio = Math.max(
    Math.abs(dx) / node.width,
    Math.abs(dy) / node.height,
  )
  if (boundaryRatio === 0) return center
  const scale = 0.5 / boundaryRatio
  return {
    x: center.x + dx * scale,
    y: center.y + dy * scale,
  }
}

function expandedRectangle(node: EdgeRoutingNode, clearance: number): Rectangle {
  return {
    left: node.x - clearance,
    right: node.x + node.width + clearance,
    top: node.y - clearance,
    bottom: node.y + node.height + clearance,
  }
}

function curveIntersectsRectangle(points: Point[], rectangle: Rectangle) {
  for (let index = 1; index < points.length; index += 1) {
    if (segmentIntersectsRectangle(points[index - 1], points[index], rectangle)) return true
  }
  return false
}

function segmentIntersectsRectangle(start: Point, end: Point, rectangle: Rectangle) {
  if (pointInside(start, rectangle) || pointInside(end, rectangle)) return true
  const topLeft = { x: rectangle.left, y: rectangle.top }
  const topRight = { x: rectangle.right, y: rectangle.top }
  const bottomRight = { x: rectangle.right, y: rectangle.bottom }
  const bottomLeft = { x: rectangle.left, y: rectangle.bottom }
  return segmentsIntersect(start, end, topLeft, topRight)
    || segmentsIntersect(start, end, topRight, bottomRight)
    || segmentsIntersect(start, end, bottomRight, bottomLeft)
    || segmentsIntersect(start, end, bottomLeft, topLeft)
}

function pointInside(point: Point, rectangle: Rectangle) {
  return point.x > rectangle.left
    && point.x < rectangle.right
    && point.y > rectangle.top
    && point.y < rectangle.bottom
}

function polylinesCross(left: Point[], right: Point[]) {
  for (let leftIndex = 1; leftIndex < left.length; leftIndex += 1) {
    for (let rightIndex = 1; rightIndex < right.length; rightIndex += 1) {
      if (segmentsIntersect(
        left[leftIndex - 1],
        left[leftIndex],
        right[rightIndex - 1],
        right[rightIndex],
      )) return true
    }
  }
  return false
}

function segmentsIntersect(a: Point, b: Point, c: Point, d: Point) {
  const first = orientation(a, b, c)
  const second = orientation(a, b, d)
  const third = orientation(c, d, a)
  const fourth = orientation(c, d, b)
  if (first * second < -GEOMETRY_EPSILON && third * fourth < -GEOMETRY_EPSILON) {
    return true
  }
  return Math.abs(first) <= GEOMETRY_EPSILON && pointOnSegment(c, a, b)
    || Math.abs(second) <= GEOMETRY_EPSILON && pointOnSegment(d, a, b)
    || Math.abs(third) <= GEOMETRY_EPSILON && pointOnSegment(a, c, d)
    || Math.abs(fourth) <= GEOMETRY_EPSILON && pointOnSegment(b, c, d)
}

function orientation(a: Point, b: Point, c: Point) {
  return (b.x - a.x) * (c.y - a.y) - (b.y - a.y) * (c.x - a.x)
}

function pointOnSegment(point: Point, start: Point, end: Point) {
  return point.x >= Math.min(start.x, end.x) - GEOMETRY_EPSILON
    && point.x <= Math.max(start.x, end.x) + GEOMETRY_EPSILON
    && point.y >= Math.min(start.y, end.y) - GEOMETRY_EPSILON
    && point.y <= Math.max(start.y, end.y) + GEOMETRY_EPSILON
}

function edgesShareEndpoint(left: EdgeRoutingEdge, right: EdgeRoutingEdge) {
  return left.source === right.source
    || left.source === right.target
    || left.target === right.source
    || left.target === right.target
}

function stableHash(value: string) {
  let result = 0
  for (let index = 0; index < value.length; index += 1) {
    result = (result * 31 + value.charCodeAt(index)) >>> 0
  }
  return result
}

const NODE_CLEARANCE = 18
const ROUTE_LANE_GAP = 56
const MAX_ROUTE_LANES = 14
const GEOMETRY_EPSILON = 0.000001
