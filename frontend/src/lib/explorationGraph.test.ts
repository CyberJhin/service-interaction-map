import { describe, expect, it } from 'vitest'
import type { GraphEdge, GraphNode, GraphResponse } from '../types/api'
import {
  analyzeExplorationGraph,
  mergeExplorationGraphs,
  parseExpandedServiceIds,
} from './explorationGraph'

describe('parseExpandedServiceIds', () => {
  it('removes duplicates, empty values and the primary root', () => {
    expect(parseExpandedServiceIds('b,a,b,,c', 'a')).toEqual(['b', 'c'])
  })
})

describe('mergeExplorationGraphs', () => {
  it('merges one-hop responses, preserves relations and recalculates levels from the primary root', () => {
    const primary = graph('a', [node('a', 0), node('b', 1)], [edge('a-b', 'a', 'b')])
    const expanded = graph(
      'b',
      [node('a', 1), node('b', 0), node('c', 1)],
      [edge('a-b', 'a', 'b'), edge('b-c', 'b', 'c')],
    )

    const merged = mergeExplorationGraphs('a', [primary, expanded])

    expect(merged?.nodes.map(({ id, level }) => [id, level])).toEqual([
      ['a', 0],
      ['b', 1],
      ['c', 2],
    ])
    expect(merged?.edges.map(({ id }) => id)).toEqual(['a-b', 'b-c'])
    expect(merged?.rootServiceId).toBe('a')
    expect(merged?.query.depth).toBe(1)
  })

  it('does not build a graph from an expansion response without the requested primary root', () => {
    const expanded = graph('b', [node('b', 0), node('c', 1)], [edge('b-c', 'b', 'c')])

    expect(mergeExplorationGraphs('a', [expanded])).toBeUndefined()
  })
})

describe('analyzeExplorationGraph', () => {
  it('keeps only expansions that add nodes or relations', () => {
    const primary = graph(
      'a',
      [node('a', 0), node('b', 1), node('c', 1)],
      [edge('a-b', 'a', 'b'), edge('a-c', 'a', 'c')],
    )
    const noOp = graph('b', [node('a', 1), node('b', 0)], [edge('a-b', 'a', 'b')])
    const relationOnly = graph(
      'c',
      [node('b', 1), node('c', 0)],
      [edge('b-c', 'b', 'c')],
    )

    const analysis = analyzeExplorationGraph('a', [primary, noOp, relationOnly], ['b', 'c'])

    expect(analysis.acceptedExpansionIds).toEqual(['c'])
    expect(analysis.contributions.b.status).toBe('ALREADY_VISIBLE')
    expect(analysis.contributions.c).toMatchObject({
      status: 'ADDED',
      addedNodeIds: [],
      addedEdgeIds: ['b-c'],
    })
    expect(analysis.graph?.edges.map(({ id }) => id)).toEqual(['a-b', 'a-c', 'b-c'])
  })

  it('keeps a shared relation while another accepted branch still provides it', () => {
    const primary = graph(
      'root',
      [node('root', 0), node('a', 1), node('b', 1)],
      [edge('root-a', 'root', 'a'), edge('root-b', 'root', 'b')],
    )
    const fromA = graph(
      'a',
      [node('a', 0), node('b', 1), node('c', 1)],
      [edge('a-b', 'a', 'b'), edge('a-c', 'a', 'c')],
    )
    const fromB = graph(
      'b',
      [node('a', 1), node('b', 0), node('d', 1)],
      [edge('a-b', 'a', 'b'), edge('b-d', 'b', 'd')],
    )

    const both = analyzeExplorationGraph('root', [primary, fromA, fromB], ['a', 'b'])
    const onlyB = analyzeExplorationGraph('root', [primary, fromB], ['b'])

    expect(both.acceptedExpansionIds).toEqual(['a', 'b'])
    expect(onlyB.graph?.edges.map(({ id }) => id)).toContain('a-b')
    expect(onlyB.graph?.edges.map(({ id }) => id)).not.toContain('a-c')
  })

  it('drops a dependent expansion when its service is no longer reachable', () => {
    const primary = graph('root', [node('root', 0), node('a', 1)], [edge('root-a', 'root', 'a')])
    const orphan = graph('b', [node('b', 0), node('c', 1)], [edge('b-c', 'b', 'c')])

    const analysis = analyzeExplorationGraph('root', [primary, orphan], ['b'])

    expect(analysis.acceptedExpansionIds).toEqual([])
    expect(analysis.contributions.b.status).toBe('UNREACHABLE')
    expect(analysis.graph?.nodes.map(({ id }) => id)).toEqual(['root', 'a'])
  })

  it('distinguishes an empty response from an already visible branch', () => {
    const primary = graph('a', [node('a', 0), node('b', 1)], [edge('a-b', 'a', 'b')])
    const empty = graph('b', [node('b', 0)], [])

    const analysis = analyzeExplorationGraph('a', [primary, empty], ['b'])

    expect(analysis.contributions.b.status).toBe('NO_RELATIONS')
  })
})

function graph(rootServiceId: string, nodes: GraphNode[], edges: GraphEdge[]): GraphResponse {
  return {
    catalogId: 'catalog-test',
    rootServiceId,
    query: {
      depth: 1,
      direction: 'BOTH',
      protocols: ['REST'],
      includeUnresolved: true,
      includeSelfLoops: false,
    },
    nodes,
    edges,
    warnings: [],
  }
}

function node(id: string, level: number): GraphNode {
  return {
    id,
    displayName: id,
    level,
    resolved: true,
    declaredName: id,
    directoryName: id,
    diagnosticCounts: { warning: 0, error: 0 },
  }
}

function edge(id: string, source: string, target: string): GraphEdge {
  return {
    id,
    source,
    target,
    protocols: ['REST'],
    confidence: 'HIGH',
    summary: { restIntegrationCount: 1, destinationCount: 0 },
  }
}
