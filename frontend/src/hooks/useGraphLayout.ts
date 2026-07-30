import { useEffect, useRef, useState } from 'react'
import type { GraphDirection, LayoutMode } from '../types/api'
import type {
  LayoutEdgeInput,
  LayoutNodeInput,
  LayoutResponse,
} from '../lib/layout'

interface GraphLayoutState {
  positions: LayoutResponse['positions']
  pending: boolean
  warning?: string
  error?: string
}

export function useGraphLayout(
  nodes: LayoutNodeInput[],
  edges: LayoutEdgeInput[],
  mode: LayoutMode,
  direction: GraphDirection,
): GraphLayoutState {
  const workerRef = useRef<Worker | null>(null)
  const requestIdRef = useRef(0)
  const [state, setState] = useState<GraphLayoutState>({
    positions: {},
    pending: false,
  })

  useEffect(() => {
    const worker = new Worker(new URL('../workers/layout.worker.ts', import.meta.url), { type: 'module' })
    workerRef.current = worker
    worker.onmessage = (event: MessageEvent<LayoutResponse>) => {
      if (event.data.requestId !== requestIdRef.current) return
      setState({
        positions: event.data.positions,
        pending: false,
        warning: event.data.warning,
        error: event.data.error,
      })
    }
    worker.onerror = (event) => {
      setState((current) => ({
        ...current,
        pending: false,
        error: event.message,
      }))
    }
    return () => {
      worker.terminate()
      workerRef.current = null
    }
  }, [])

  useEffect(() => {
    requestIdRef.current += 1
    if (!nodes.length || !workerRef.current) {
      setState((current) => ({ ...current, pending: false }))
      return
    }
    setState((current) => ({ ...current, pending: true, warning: undefined, error: undefined }))
    const requestId = requestIdRef.current
    const timeout = window.setTimeout(() => {
      workerRef.current?.postMessage({
        requestId,
        mode,
        direction,
        nodes,
        edges,
      })
    }, 100)
    return () => window.clearTimeout(timeout)
  }, [nodes, edges, mode, direction])

  return state
}
