import { describe, expect, it } from 'vitest'
import type { SavedMapState } from '../types/api'
import { LEGACY_VIEWPORT, savedMapStatesEqual } from './savedMapState'

const state: SavedMapState = {
  schemaVersion: 1,
  rootServiceIds: ['root-service'],
  depth: 1,
  expandedServiceIds: ['billing-service'],
  hiddenServiceIds: [],
  protocols: ['REST', 'KAFKA'],
  direction: 'BOTH',
  layout: 'RADIAL',
  viewport: LEGACY_VIEWPORT,
  selectedElement: null,
}

describe('savedMapStatesEqual', () => {
  it('ignores camera coordinates and collection order', () => {
    expect(savedMapStatesEqual(state, {
      ...state,
      expandedServiceIds: [...state.expandedServiceIds].reverse(),
      protocols: [...state.protocols].reverse(),
      viewport: { x: 615.25, y: -284.5, zoom: 0.2 },
    })).toBe(true)
  })

  it('detects semantic map changes', () => {
    expect(savedMapStatesEqual(state, { ...state, depth: 2 })).toBe(false)
  })

  it('ignores a selection that cannot be restored', () => {
    expect(savedMapStatesEqual(state, { ...state, selectedElement: 'node:missing-service' })).toBe(true)
  })
})
