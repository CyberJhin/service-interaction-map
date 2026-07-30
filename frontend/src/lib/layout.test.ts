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
