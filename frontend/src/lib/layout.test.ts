import { describe, expect, it } from 'vitest'
import { radialLayout } from './layout'
import type { GraphNode } from '../types/api'

const root: GraphNode = {
  id: 'root',
  displayName: 'root',
  level: 0,
  resolved: true,
  declaredName: 'root',
  directoryName: 'root',
  diagnosticCounts: { warning: 0, error: 0 },
}

describe('radialLayout', () => {
  it('keeps the root centered', () => {
    expect(radialLayout([{ id: root.id, level: 0, width: 220, height: 90 }], []))
      .toEqual({ root: { x: -110, y: -45 } })
  })

  it('returns stable positions regardless of input order', () => {
    const nodes = [
      { id: 'root', level: 0, width: 220, height: 90 },
      { id: 'b', level: 1, width: 180, height: 72 },
      { id: 'a', level: 1, width: 180, height: 72 },
    ]
    const edges = [
      { id: 'root-b', source: 'root', target: 'b' },
      { id: 'root-a', source: 'root', target: 'a' },
    ]
    expect(radialLayout(nodes, edges)).toEqual(radialLayout([...nodes].reverse(), [...edges].reverse()))
  })

  it('distributes radial peers to distinct positions', () => {
    const result = radialLayout([
      { id: 'root', level: 0, width: 220, height: 90 },
      { id: 'a', level: 1, width: 180, height: 72 },
      { id: 'b', level: 1, width: 180, height: 72 },
    ], [])
    expect(result.a).not.toEqual(result.b)
  })

  it('keeps wide root and service cards apart with room for an edge label', () => {
    const nodes = [
      { id: 'root', level: 0, width: 260, height: 90 },
      { id: 'a', level: 1, width: 220, height: 72 },
      { id: 'b', level: 1, width: 220, height: 72 },
      { id: 'c', level: 1, width: 220, height: 72 },
      { id: 'd', level: 1, width: 220, height: 72 },
    ]
    const positions = radialLayout(nodes, [])
    const rootRect = rectangle(nodes[0], positions.root)

    nodes.slice(1).forEach((node) => {
      expect(rectangleDistance(rootRect, rectangle(node, positions[node.id]))).toBeGreaterThanOrEqual(95)
    })
  })

  it('keeps consecutive rings separated for dynamically sized cards', () => {
    const nodes = [
      { id: 'root', level: 0, width: 260, height: 110 },
      { id: 'inner', level: 1, width: 240, height: 120 },
      { id: 'outer', level: 2, width: 220, height: 140 },
    ]
    const positions = radialLayout(nodes, [])

    expect(rectangleDistance(
      rectangle(nodes[1], positions.inner),
      rectangle(nodes[2], positions.outer),
    )).toBeGreaterThanOrEqual(95)
  })

  it('keeps a single-child branch in one radial sector', () => {
    const nodes = [
      { id: 'root', level: 0, width: 220, height: 90 },
      { id: 'parent', level: 1, width: 180, height: 72 },
      { id: 'child', level: 2, width: 180, height: 72 },
      { id: 'grandchild', level: 3, width: 180, height: 72 },
    ]
    const positions = radialLayout(nodes, [
      { id: 'root-parent', source: 'root', target: 'parent' },
      { id: 'parent-child', source: 'parent', target: 'child' },
      { id: 'child-grandchild', source: 'child', target: 'grandchild' },
    ])

    expect(angularDistance(
      centerAngle(nodes[1], positions.parent),
      centerAngle(nodes[2], positions.child),
    )).toBeLessThan(0.001)
    expect(angularDistance(
      centerAngle(nodes[2], positions.child),
      centerAngle(nodes[3], positions.grandchild),
    )).toBeLessThan(0.001)
  })

  it('places a multi-parent child near its parent sector instead of an unrelated branch', () => {
    const nodes = [
      { id: 'root', level: 0, width: 220, height: 90 },
      { id: 'a-parent', level: 1, width: 180, height: 72 },
      { id: 'b-parent', level: 1, width: 180, height: 72 },
      { id: 'z-unrelated', level: 1, width: 180, height: 72 },
      { id: 'shared-child', level: 2, width: 180, height: 72 },
    ]
    const positions = radialLayout(nodes, [
      { id: 'root-a', source: 'root', target: 'a-parent' },
      { id: 'root-b', source: 'root', target: 'b-parent' },
      { id: 'root-z', source: 'root', target: 'z-unrelated' },
      { id: 'a-shared', source: 'a-parent', target: 'shared-child' },
      { id: 'b-shared', source: 'b-parent', target: 'shared-child' },
    ])
    const childAngle = centerAngle(nodes[4], positions['shared-child'])
    const parentDistance = Math.min(
      angularDistance(childAngle, centerAngle(nodes[1], positions['a-parent'])),
      angularDistance(childAngle, centerAngle(nodes[2], positions['b-parent'])),
    )
    const unrelatedDistance = angularDistance(
      childAngle,
      centerAngle(nodes[3], positions['z-unrelated']),
    )

    expect(parentDistance).toBeLessThan(unrelatedDistance)
  })

  it('keeps descendants grouped with their primary parent subtree', () => {
    const nodes = [
      { id: 'root', level: 0, width: 220, height: 90 },
      { id: 'alpha', level: 1, width: 180, height: 72 },
      { id: 'beta', level: 1, width: 180, height: 72 },
      { id: 'alpha-child', level: 2, width: 180, height: 72 },
      { id: 'beta-child', level: 2, width: 180, height: 72 },
    ]
    const positions = radialLayout(nodes, [
      { id: 'root-alpha', source: 'root', target: 'alpha' },
      { id: 'root-beta', source: 'root', target: 'beta' },
      { id: 'alpha-child', source: 'alpha', target: 'alpha-child' },
      { id: 'beta-child', source: 'beta', target: 'beta-child' },
    ])

    expect(angularDistance(
      centerAngle(nodes[3], positions['alpha-child']),
      centerAngle(nodes[1], positions.alpha),
    )).toBeLessThan(angularDistance(
      centerAngle(nodes[3], positions['alpha-child']),
      centerAngle(nodes[2], positions.beta),
    ))
  })

  it('compacts a dense first level into stable orbits when a branch is expanded', () => {
    const firstLevel = Array.from({ length: 30 }, (_, index) => ({
      id: `service-${String(index + 1).padStart(2, '0')}`,
      level: 1,
      width: 220,
      height: 72,
    }))
    const children = Array.from({ length: 6 }, (_, index) => ({
      id: `child-${String(index + 1).padStart(2, '0')}`,
      level: 2,
      width: 220,
      height: 72,
    }))
    const baseNodes = [
      { id: 'root', level: 0, width: 260, height: 90 },
      ...firstLevel,
    ]
    const baseEdges = firstLevel.map((node, index) => ({
      id: `root-${index}`,
      source: 'root',
      target: node.id,
    }))
    const expandedNodes = [...baseNodes, ...children]
    const expandedEdges = [
      ...baseEdges,
      ...children.map((node, index) => ({
        id: `child-${index}`,
        source: firstLevel[0].id,
        target: node.id,
      })),
    ]

    const initial = radialLayout(baseNodes, baseEdges)
    const expanded = radialLayout(expandedNodes, expandedEdges)

    baseNodes.forEach((node) => {
      expect(expanded[node.id]).toEqual(initial[node.id])
    })

    const firstLevelRadii = firstLevel.map((node) => centerRadius(node, initial[node.id]))
    expect(new Set(firstLevelRadii.map(Math.round)).size).toBe(2)
    expect(Math.max(...firstLevelRadii)).toBeLessThan(1_100)
    expectNoRectangleOverlaps(firstLevel, initial)

    const outerFirstLevelRadius = Math.max(...firstLevelRadii)
    expect(children.every((node) => (
      centerRadius(node, expanded[node.id]) > outerFirstLevelRadius
    ))).toBe(true)
    expect(children.every((node) => (
      angularDistance(
        centerAngle(node, expanded[node.id]),
        centerAngle(firstLevel[0], expanded[firstLevel[0].id]),
      ) < Math.PI / 2
    ))).toBe(true)
  })

  it('places a dense child hub and its neighbors in a separate local sector', () => {
    const regularNeighbors = Array.from({ length: 30 }, (_, index) => ({
      id: `primary-neighbor-${String(index + 1).padStart(2, '0')}`,
      level: 1,
      width: 220,
      height: 72,
    }))
    const secondaryHub = {
      id: 'secondary-hub',
      level: 1,
      width: 220,
      height: 72,
    }
    const secondaryNeighbors = Array.from({ length: 30 }, (_, index) => ({
      id: `secondary-neighbor-${String(index + 1).padStart(2, '0')}`,
      level: 2,
      width: 220,
      height: 72,
    }))
    const baseNodes = [
      { id: 'root', level: 0, width: 260, height: 90 },
      ...regularNeighbors,
      secondaryHub,
    ]
    const baseEdges = [...regularNeighbors, secondaryHub].map((node, index) => ({
      id: `root-${index}`,
      source: 'root',
      target: node.id,
    }))
    const expandedNodes = [...baseNodes, ...secondaryNeighbors]
    const expandedEdges = [
      ...baseEdges,
      ...secondaryNeighbors.map((node, index) => ({
        id: `secondary-${index}`,
        source: secondaryHub.id,
        target: node.id,
      })),
    ]

    const initial = radialLayout(baseNodes, baseEdges)
    const expanded = radialLayout(expandedNodes, expandedEdges)

    regularNeighbors.forEach((node) => {
      expect(expanded[node.id]).toEqual(initial[node.id])
    })
    expect(centerRadius(secondaryHub, expanded[secondaryHub.id]))
      .toBeGreaterThan(Math.max(...regularNeighbors.map(
        (node) => centerRadius(node, expanded[node.id]),
      )))

    const rootCenter = nodeCenter(baseNodes[0], expanded.root)
    const hubCenter = nodeCenter(secondaryHub, expanded[secondaryHub.id])
    const meanDistanceToHub = secondaryNeighbors.reduce((sum, node) => (
      sum + pointDistance(nodeCenter(node, expanded[node.id]), hubCenter)
    ), 0) / secondaryNeighbors.length
    const meanDistanceToRoot = secondaryNeighbors.reduce((sum, node) => (
      sum + pointDistance(nodeCenter(node, expanded[node.id]), rootCenter)
    ), 0) / secondaryNeighbors.length
    expect(meanDistanceToHub).toBeLessThan(meanDistanceToRoot / 2)
    expectNoRectangleOverlaps(expandedNodes, expanded)
  })

  it('allocates independent sectors to multiple dense child hubs', () => {
    const rootNode = { id: 'root', level: 0, width: 260, height: 90 }
    const hubs = ['alpha-hub', 'beta-hub'].map((id) => ({
      id,
      level: 1,
      width: 220,
      height: 72,
    }))
    const regularNeighbors = Array.from({ length: 8 }, (_, index) => ({
      id: `regular-${index}`,
      level: 1,
      width: 220,
      height: 72,
    }))
    const branchNodes = hubs.flatMap((hub) => Array.from(
      { length: 12 },
      (_, index) => ({
        id: `${hub.id}-child-${index}`,
        level: 2,
        width: 220,
        height: 72,
      }),
    ))
    const nodes = [rootNode, ...hubs, ...regularNeighbors, ...branchNodes]
    const edges = [
      ...[...hubs, ...regularNeighbors].map((node, index) => ({
        id: `root-${index}`,
        source: rootNode.id,
        target: node.id,
      })),
      ...branchNodes.map((node, index) => ({
        id: `branch-${index}`,
        source: node.id.startsWith('alpha') ? hubs[0].id : hubs[1].id,
        target: node.id,
      })),
    ]

    const positions = radialLayout(nodes, edges)
    const alphaCenter = nodeCenter(hubs[0], positions[hubs[0].id])
    const betaCenter = nodeCenter(hubs[1], positions[hubs[1].id])
    expect(pointDistance(alphaCenter, betaCenter)).toBeGreaterThan(1_000)
    branchNodes.forEach((node) => {
      const ownHub = node.id.startsWith('alpha') ? alphaCenter : betaCenter
      const otherHub = node.id.startsWith('alpha') ? betaCenter : alphaCenter
      const childCenter = nodeCenter(node, positions[node.id])
      expect(pointDistance(childCenter, ownHub))
        .toBeLessThan(pointDistance(childCenter, otherHub))
    })
    expectNoRectangleOverlaps(nodes, positions)
  })

  it('keeps dense branch ownership when cross-cluster relations add extra parents', () => {
    const rootNode = { id: 'root', level: 0, width: 260, height: 90 }
    const secondaryHub = { id: 'z-secondary-hub', level: 1, width: 220, height: 72 }
    const primaryNeighbors = Array.from({ length: 16 }, (_, index) => ({
      id: `a-primary-${String(index + 1).padStart(2, '0')}`,
      level: 1,
      width: 220,
      height: 72,
    }))
    const secondaryNeighbors = Array.from({ length: 16 }, (_, index) => ({
      id: `b-secondary-${String(index + 1).padStart(2, '0')}`,
      level: 2,
      width: 220,
      height: 72,
    }))
    const nodes = [rootNode, ...primaryNeighbors, secondaryHub, ...secondaryNeighbors]
    const edges = [
      ...[...primaryNeighbors, secondaryHub].map((node, index) => ({
        id: `root-${index}`,
        source: rootNode.id,
        target: node.id,
      })),
      ...secondaryNeighbors.map((node, index) => ({
        id: `secondary-${index}`,
        source: secondaryHub.id,
        target: node.id,
      })),
      ...secondaryNeighbors.slice(0, 8).map((node, index) => ({
        id: `cross-${index}`,
        source: primaryNeighbors[index].id,
        target: node.id,
      })),
      // A reciprocal relation must not be counted as a second structural child.
      {
        id: 'cross-reverse',
        source: secondaryNeighbors[0].id,
        target: primaryNeighbors[0].id,
      },
    ]

    const positions = radialLayout(nodes, edges)
    const rootCenter = nodeCenter(rootNode, positions[rootNode.id])
    const secondaryHubCenter = nodeCenter(secondaryHub, positions[secondaryHub.id])

    expect(centerRadius(secondaryHub, positions[secondaryHub.id]))
      .toBeGreaterThan(Math.max(...primaryNeighbors.map(
        (node) => centerRadius(node, positions[node.id]),
      )))
    secondaryNeighbors.forEach((node) => {
      const childCenter = nodeCenter(node, positions[node.id])
      expect(pointDistance(childCenter, secondaryHubCenter))
        .toBeLessThan(pointDistance(childCenter, rootCenter))
    })
    expectNoRectangleOverlaps(nodes, positions)
  })

  it('lays out 200 nodes within the three second MVP budget', () => {
    const nodes = Array.from({ length: 200 }, (_, index) => ({
      id: index === 0 ? 'root' : `service-${index}`,
      level: index === 0 ? 0 : ((index - 1) % 5) + 1,
      width: index === 0 ? 220 : 180,
      height: index === 0 ? 90 : 72,
    }))
    const edges = nodes.slice(1).map((node, index) => ({
      id: `relation-${index}`,
      source: 'root',
      target: node.id,
    }))

    const startedAt = performance.now()
    const result = radialLayout(nodes, edges)
    const elapsed = performance.now() - startedAt

    expect(Object.keys(result)).toHaveLength(200)
    expect(elapsed).toBeLessThan(3_000)
  })
})

function rectangle(
  node: { width: number; height: number },
  position: { x: number; y: number },
) {
  return {
    left: position.x,
    right: position.x + node.width,
    top: position.y,
    bottom: position.y + node.height,
  }
}

function rectangleDistance(
  left: ReturnType<typeof rectangle>,
  right: ReturnType<typeof rectangle>,
) {
  const horizontal = Math.max(left.left - right.right, right.left - left.right, 0)
  const vertical = Math.max(left.top - right.bottom, right.top - left.bottom, 0)
  return Math.hypot(horizontal, vertical)
}

function centerAngle(
  node: { width: number; height: number },
  position: { x: number; y: number },
) {
  return Math.atan2(
    position.y + node.height / 2,
    position.x + node.width / 2,
  )
}

function centerRadius(
  node: { width: number; height: number },
  position: { x: number; y: number },
) {
  return Math.hypot(
    position.x + node.width / 2,
    position.y + node.height / 2,
  )
}

function nodeCenter(
  node: { width: number; height: number },
  position: { x: number; y: number },
) {
  return {
    x: position.x + node.width / 2,
    y: position.y + node.height / 2,
  }
}

function pointDistance(
  left: { x: number; y: number },
  right: { x: number; y: number },
) {
  return Math.hypot(left.x - right.x, left.y - right.y)
}

function expectNoRectangleOverlaps(
  nodes: Array<{ id: string; width: number; height: number }>,
  positions: Record<string, { x: number; y: number }>,
) {
  const rectangles = nodes.map((node) => ({
    id: node.id,
    ...rectangle(node, positions[node.id]),
  }))
  const overlaps = rectangles.flatMap((left, leftIndex) => (
    rectangles.slice(leftIndex + 1).flatMap((right) => {
      const overlapWidth = Math.min(left.right, right.right) - Math.max(left.left, right.left)
      const overlapHeight = Math.min(left.bottom, right.bottom) - Math.max(left.top, right.top)
      return overlapWidth > 0 && overlapHeight > 0
        ? [`${left.id}:${right.id}`]
        : []
    })
  ))
  expect(overlaps).toEqual([])
}

function angularDistance(left: number, right: number) {
  const difference = Math.abs(left - right) % (Math.PI * 2)
  return Math.min(difference, Math.PI * 2 - difference)
}
