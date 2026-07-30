import ELK from 'elkjs/lib/elk-api.js'
import elkWorkerUrl from 'elkjs/lib/elk-worker.min.js?url'
import { radialLayout, type LayoutRequest, type LayoutResponse } from '../lib/layout'

const elk = new ELK({ workerUrl: elkWorkerUrl })

self.onmessage = async (event: MessageEvent<LayoutRequest>) => {
  const request = event.data
  try {
    const positions = request.mode === 'RADIAL'
      ? radialLayout(request.nodes, request.edges)
      : await layeredLayout(request)
    const largestLevel = Math.max(
      0,
      ...request.nodes.map((node) => request.nodes.filter((candidate) => candidate.level === node.level).length),
    )
    const response: LayoutResponse = {
      requestId: request.requestId,
      positions,
      warning: largestLevel > 24
        ? 'На одном уровне много сервисов. Layered layout может быть читаемее.'
        : undefined,
    }
    self.postMessage(response)
  } catch (error) {
    const response: LayoutResponse = {
      requestId: request.requestId,
      positions: radialLayout(request.nodes, request.edges),
      error: error instanceof Error ? error.message : 'Layout calculation failed',
    }
    self.postMessage(response)
  }
}

async function layeredLayout(request: LayoutRequest) {
  const graph = await elk.layout({
    id: 'root',
    layoutOptions: {
      'elk.algorithm': 'layered',
      'elk.direction': request.direction === 'INCOMING' ? 'LEFT' : 'RIGHT',
      'elk.edgeRouting': 'SPLINES',
      'elk.spacing.nodeNode': '56',
      'elk.layered.spacing.nodeNodeBetweenLayers': '160',
      'elk.layered.crossingMinimization.strategy': 'LAYER_SWEEP',
      'elk.layered.nodePlacement.strategy': 'BRANDES_KOEPF',
      'elk.randomSeed': '17',
    },
    children: request.nodes
      .slice()
      .sort((left, right) => left.id.localeCompare(right.id))
      .map((node) => ({
        id: node.id,
        width: node.width,
        height: node.height,
        layoutOptions: {
          'elk.layered.layering.layerConstraint': node.level === 0 ? 'FIRST' : 'NONE',
        },
      })),
    edges: request.edges
      .slice()
      .sort((left, right) => left.id.localeCompare(right.id))
      .map((edge) => ({
        id: edge.id,
        sources: [edge.source],
        targets: [edge.target],
      })),
  })
  return Object.fromEntries(
    graph.children?.map((node) => [
      node.id,
      { x: node.x ?? 0, y: node.y ?? 0 },
    ]) ?? [],
  )
}
