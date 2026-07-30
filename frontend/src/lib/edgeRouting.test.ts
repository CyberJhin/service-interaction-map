import { describe, expect, it } from 'vitest'
import {
  calculateEdgeRouteOffsets,
  curveIntersectsNode,
  sampleOffsetCurve,
} from './edgeRouting'

describe('calculateEdgeRouteOffsets', () => {
  it('keeps a direct route when the space between cards is clear', () => {
    expect(calculateEdgeRouteOffsets([
      node('source', -40, -30),
      node('target', 360, -30),
    ], [
      { id: 'source-target', source: 'source', target: 'target' },
    ])).toEqual({ 'source-target': 0 })
  })

  it('routes an edge around a card placed between its endpoints', () => {
    const nodes = [
      node('source', -40, -30),
      node('obstacle', 160, -45, 120, 90),
      node('target', 400, -30),
    ]
    const offsets = calculateEdgeRouteOffsets(nodes, [
      { id: 'source-target', source: 'source', target: 'target' },
    ])
    const offset = offsets['source-target']
    const points = sampleOffsetCurve(
      { x: 40, y: 0 },
      { x: 400, y: 0 },
      offset,
    )

    expect(offset).not.toBe(0)
    expect(curveIntersectsNode(points, nodes[1])).toBe(false)
  })

  it('separates crossing routes that do not share endpoints', () => {
    const nodes = [
      node('left', -101, -1, 2, 2),
      node('right', 99, -1, 2, 2),
      node('top', -1, -301, 2, 2),
      node('bottom', -1, 299, 2, 2),
    ]
    const offsets = calculateEdgeRouteOffsets(nodes, [
      { id: 'a-horizontal', source: 'left', target: 'right' },
      { id: 'b-vertical', source: 'top', target: 'bottom' },
    ])

    expect(offsets['a-horizontal']).toBe(0)
    expect(offsets['b-vertical']).not.toBe(0)
  })

  it('returns the same routes regardless of input order', () => {
    const nodes = [
      node('source', -40, -30),
      node('obstacle', 160, -45, 120, 90),
      node('target', 400, -30),
    ]
    const edges = [
      { id: 'source-target', source: 'source', target: 'target' },
      { id: 'target-source', source: 'target', target: 'source' },
    ]

    expect(calculateEdgeRouteOffsets(nodes, edges)).toEqual(
      calculateEdgeRouteOffsets([...nodes].reverse(), [...edges].reverse()),
    )
  })
})

function node(
  id: string,
  x: number,
  y: number,
  width = 80,
  height = 60,
) {
  return { id, x, y, width, height }
}
