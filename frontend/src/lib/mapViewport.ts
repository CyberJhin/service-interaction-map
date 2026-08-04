export interface PositionedNodeBounds {
  id: string
  x: number
  y: number
  width: number
  height: number
}

export interface GraphBounds {
  x: number
  y: number
  width: number
  height: number
}

export function symmetricGraphBounds(
  nodes: PositionedNodeBounds[],
  rootId: string,
): GraphBounds | null {
  if (nodes.length === 0) return null

  const root = nodes.find((node) => node.id === rootId)
  if (!root) return null

  const minX = Math.min(...nodes.map((node) => node.x))
  const minY = Math.min(...nodes.map((node) => node.y))
  const maxX = Math.max(...nodes.map((node) => node.x + node.width))
  const maxY = Math.max(...nodes.map((node) => node.y + node.height))
  const rootCenterX = root.x + root.width / 2
  const rootCenterY = root.y + root.height / 2
  const halfWidth = Math.max(rootCenterX - minX, maxX - rootCenterX, root.width / 2)
  const halfHeight = Math.max(rootCenterY - minY, maxY - rootCenterY, root.height / 2)

  return {
    x: rootCenterX - halfWidth,
    y: rootCenterY - halfHeight,
    width: Math.max(1, halfWidth * 2),
    height: Math.max(1, halfHeight * 2),
  }
}
