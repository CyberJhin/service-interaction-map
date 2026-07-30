import { create } from 'zustand'
import type { LayoutMode } from '../types/api'

interface UiState {
  selectedNodeId: string | null
  selectedEdgeId: string | null
  sidebarCollapsed: boolean
  layoutMode: LayoutMode
  minimapVisible: boolean
  selectNode: (id: string | null) => void
  selectEdge: (id: string | null) => void
  toggleSidebar: () => void
  setLayoutMode: (mode: LayoutMode) => void
  toggleMinimap: () => void
  clearSelection: () => void
}

export const useUiStore = create<UiState>((set) => ({
  selectedNodeId: null,
  selectedEdgeId: null,
  sidebarCollapsed: false,
  layoutMode: 'RADIAL',
  minimapVisible: true,
  selectNode: (id) => set({ selectedNodeId: id, selectedEdgeId: null }),
  selectEdge: (id) => set({ selectedEdgeId: id, selectedNodeId: null }),
  toggleSidebar: () => set((state) => ({ sidebarCollapsed: !state.sidebarCollapsed })),
  setLayoutMode: (layoutMode) => set({ layoutMode }),
  toggleMinimap: () => set((state) => ({ minimapVisible: !state.minimapVisible })),
  clearSelection: () => set({ selectedNodeId: null, selectedEdgeId: null }),
}))
