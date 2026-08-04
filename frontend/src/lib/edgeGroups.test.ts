import { describe, expect, it } from 'vitest'
import type { GraphEdge } from '../types/api'
import {
  DENSE_NODE_EDGE_THRESHOLD,
  denseVisualEdgeIds,
  groupGraphEdges,
} from './edgeGroups'

describe('groupGraphEdges', () => {
  it('combines reciprocal relations without losing their direction or ids', () => {
    const groups = groupGraphEdges([
      edge('rest', 'service-a', 'service-b', ['REST']),
      edge('rabbit', 'service-b', 'service-a', ['RABBITMQ']),
    ])

    expect(groups).toHaveLength(1)
    expect(groups[0]).toMatchObject({
      source: 'service-a',
      target: 'service-b',
      relationIds: ['rabbit', 'rest'],
      protocols: ['REST', 'RABBITMQ'],
    })
    expect(groups[0].directions).toEqual([
      {
        source: 'service-a',
        target: 'service-b',
        relationIds: ['rest'],
        protocols: ['REST'],
        restOperationCount: 1,
      },
      {
        source: 'service-b',
        target: 'service-a',
        relationIds: ['rabbit'],
        protocols: ['RABBITMQ'],
        restOperationCount: 0,
      },
    ])
  })

  it('combines protocols travelling in the same direction into one label group', () => {
    const groups = groupGraphEdges([
      edge('rest', 'service-a', 'service-b', ['REST']),
      edge('messages', 'service-a', 'service-b', ['KAFKA', 'RABBITMQ']),
    ])

    expect(groups).toHaveLength(1)
    expect(groups[0].directions).toEqual([
      {
        source: 'service-a',
        target: 'service-b',
        relationIds: ['messages', 'rest'],
        protocols: ['REST', 'KAFKA', 'RABBITMQ'],
        restOperationCount: 1,
      },
    ])
  })

  it('is stable regardless of API order', () => {
    const edges = [
      edge('z', 'service-b', 'service-a', ['RABBITMQ']),
      edge('a', 'service-a', 'service-b', ['REST']),
    ]

    expect(groupGraphEdges(edges)).toEqual(groupGraphEdges(edges.slice().reverse()))
  })

  it('marks only edges incident to a dense node for compact labels', () => {
    const denseEdges = Array.from(
      { length: DENSE_NODE_EDGE_THRESHOLD },
      (_, index) => edge(`dense-${index}`, 'hub', `leaf-${index}`, ['REST']),
    )
    const isolated = edge('isolated', 'outside-a', 'outside-b', ['REST'])
    const groups = groupGraphEdges([...denseEdges, isolated])
    const compactIds = denseVisualEdgeIds(groups)

    expect(compactIds.size).toBe(DENSE_NODE_EDGE_THRESHOLD)
    expect([...compactIds].every((id) => id.includes('hub'))).toBe(true)
    expect([...compactIds].some((id) => id.includes('outside'))).toBe(false)
  })
})

function edge(
  id: string,
  source: string,
  target: string,
  protocols: GraphEdge['protocols'],
): GraphEdge {
  return {
    id,
    source,
    target,
    protocols,
    confidence: 'HIGH',
    summary: {
      restIntegrationCount: protocols.includes('REST') ? 1 : 0,
      destinationCount: protocols.some((protocol) => protocol !== 'REST') ? 1 : 0,
    },
  }
}
