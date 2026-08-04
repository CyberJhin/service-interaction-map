import type { SavedMapState, SavedMapViewport } from '../types/api'

export const LEGACY_VIEWPORT: SavedMapViewport = { x: 0, y: 0, zoom: 1 }

export function savedMapStatesEqual(left: SavedMapState, right: SavedMapState) {
  return comparableState(left) === comparableState(right)
}

function comparableState(state: SavedMapState) {
  return JSON.stringify({
    ...state,
    rootServiceIds: [...state.rootServiceIds].sort(),
    expandedServiceIds: [...state.expandedServiceIds].sort(),
    hiddenServiceIds: [...state.hiddenServiceIds].sort(),
    protocols: [...state.protocols].sort(),
    viewport: LEGACY_VIEWPORT,
    selectedElement: null,
  })
}
