import {
  BaseEdge,
  EdgeLabelRenderer,
  getBezierPath,
  Position,
  useInternalNode,
  useViewport,
  type Edge,
  type EdgeProps,
  type InternalNode,
} from '@xyflow/react'
import type { CSSProperties } from 'react'
import type { ServiceFlowNode } from './ServiceNode'
import type { RelationProtocol } from '../types/api'
import type { VisualEdgeDirection } from '../lib/edgeGroups'
import { protocolColor, relationStrokeColor } from '../lib/protocolColors'

export interface ProtocolEdgeData extends Record<string, unknown> {
  protocols: RelationProtocol[]
  directions: VisualEdgeDirection[]
  relationIds: string[]
  compact: boolean
  routeOffset?: number
}

export type ProtocolFlowEdge = Edge<ProtocolEdgeData, 'protocol'>

export function ProtocolEdge(props: EdgeProps<ProtocolFlowEdge>) {
  const sourceNode = useInternalNode<ServiceFlowNode>(props.source)
  const targetNode = useInternalNode<ServiceFlowNode>(props.target)
  const { zoom } = useViewport()
  if (!sourceNode || !targetNode) return null

  const selfLoop = props.source === props.target
  const points = selfLoop
    ? {
        sourceX: props.sourceX,
        sourceY: props.sourceY,
        targetX: props.targetX,
        targetY: props.targetY,
        sourcePosition: props.sourcePosition,
        targetPosition: props.targetPosition,
      }
    : getFloatingEdgeParams(sourceNode, targetNode)
  const routeOffset = props.data?.routeOffset ?? 0
  const [centerPath, centerLabelX, centerLabelY] = selfLoop
    ? getBezierPath({
        ...points,
        curvature: 0.22,
      })
    : offsetBezierPath(points, routeOffset)
  const protocols = props.data?.protocols ?? ['UNKNOWN']
  const directions = props.data?.directions ?? []
  const compact = props.data?.compact ?? false
  const selectedClass = props.selected ? ' is-selected' : ''
  const gradientId = `edge-gradient-${props.id.replace(/[^a-zA-Z0-9_-]/g, '-')}`
  const lineProtocols = orderedLineProtocols(props.source, props.target, directions, protocols)
  const lineColors = lineProtocols.map(protocolColor)
  const edgeStroke = lineColors.length > 1
    ? `url(#${gradientId})`
    : lineColors[0] ?? protocolColor('UNKNOWN')
  const labelPlacements = directionLabelPlacements(
    props.source,
    props.target,
    directions,
    points,
    centerLabelX,
    centerLabelY,
    compact,
    zoom,
  )
  const safeZoom = Math.max(zoom, 0.08)
  const compactLabelScale = compact ? Math.min(1 / safeZoom, 2.5) : 1
  const fullLabelScale = compact ? 1 / safeZoom : 1

  return (
    <>
      {lineColors.length > 1 && (
        <defs>
          <linearGradient
            id={gradientId}
            gradientUnits="userSpaceOnUse"
            x1={points.sourceX}
            y1={points.sourceY}
            x2={points.targetX}
            y2={points.targetY}
          >
            {lineColors.map((color, index) => (
              <stop
                key={`${color}-${index}`}
                offset={`${lineColors.length === 1 ? 0 : index / (lineColors.length - 1) * 100}%`}
                stopColor={color}
              />
            ))}
          </linearGradient>
        </defs>
      )}
      <BaseEdge
        id={props.id}
        path={centerPath}
        markerStart={props.markerStart}
        markerEnd={props.markerEnd}
        style={{ ...props.style, stroke: edgeStroke, strokeWidth: props.selected ? 2.8 : 1.8 }}
      />
      {labelPlacements.map((placement) => placement.connector && (
        <path
          key={`connector-${placement.key}`}
          className={`edge-label-connector${compact ? ' edge-label-connector--dense' : ''}${selectedClass}`}
          data-edge-id={props.id}
          d={`M${centerLabelX},${centerLabelY} L${placement.connector.x},${placement.connector.y}`}
          style={{ stroke: placement.color }}
        />
      ))}
      <EdgeLabelRenderer>
        {compact && (
          <div
            className={`edge-label edge-label--compact${selectedClass}`}
            data-edge-id={props.id}
            data-protocols={protocols.join(',')}
            data-relation-ids={props.data?.relationIds.join(',')}
            aria-label={`${directions.length > 1 ? 'Двусторонняя' : 'Однонаправленная'} связь: ${protocols.map(protocolLabel).join(', ')}`}
            style={{
              transform: `translate(-50%, -50%) translate(${centerLabelX}px, ${centerLabelY}px) scale(${compactLabelScale})`,
              '--edge-color': relationStrokeColor(protocols),
            } as CSSProperties}
          >
            <span className="compact-direction" aria-hidden="true">
              {directions.length > 1 ? '↔' : '→'}
            </span>
            <span className="compact-protocols" aria-hidden="true">
              {protocols.map((protocol) => (
                <span
                  key={protocol}
                  className="compact-protocol-dot"
                  data-protocol={protocol}
                  style={{ backgroundColor: protocolColor(protocol) }}
                />
              ))}
            </span>
          </div>
        )}
        {labelPlacements.map((placement) => (
          <div
            key={placement.key}
            className={`edge-label edge-label--direction edge-label--full${compact ? ' edge-label--dense' : ''}${selectedClass}`}
            data-edge-id={props.id}
            data-source={placement.direction.source}
            data-target={placement.direction.target}
            data-protocols={placement.direction.protocols.join(',')}
            data-relation-ids={placement.direction.relationIds.join(',')}
            data-label-side={placement.side}
            style={{
              transform: `translate(-50%, -50%) translate(${placement.x}px, ${placement.y}px) scale(${fullLabelScale})`,
              '--edge-color': placement.color,
            } as CSSProperties}
          >
            {placement.side === 'reverse' && (
              <span
                className="edge-direction-arrow"
                style={{ transform: `rotate(${placement.arrowAngle}deg)` }}
                aria-hidden="true"
              >
                →
              </span>
            )}
            {placement.direction.protocols.map((protocol) => (
              <span key={protocol} className={`protocol-badge protocol-badge--${protocol.toLowerCase()}`}>
                {protocol === 'REST' && placement.direction.restOperationCount > 0
                  ? `REST · ${placement.direction.restOperationCount}`
                  : protocolLabel(protocol)}
              </span>
            ))}
            {placement.side === 'forward' && (
              <span
                className="edge-direction-arrow"
                style={{ transform: `rotate(${placement.arrowAngle}deg)` }}
                aria-hidden="true"
              >
                →
              </span>
            )}
          </div>
        ))}
      </EdgeLabelRenderer>
    </>
  )
}

function offsetBezierPath(
  points: { sourceX: number; sourceY: number; targetX: number; targetY: number },
  offset: number,
): [string, number, number] {
  const dx = points.targetX - points.sourceX
  const dy = points.targetY - points.sourceY
  const length = Math.hypot(dx, dy) || 1
  const normal = { x: -dy / length, y: dx / length }
  const firstControl = {
    x: points.sourceX + dx * 0.28 + normal.x * offset,
    y: points.sourceY + dy * 0.28 + normal.y * offset,
  }
  const secondControl = {
    x: points.sourceX + dx * 0.72 + normal.x * offset,
    y: points.sourceY + dy * 0.72 + normal.y * offset,
  }
  const centerX = (
    points.sourceX
    + 3 * firstControl.x
    + 3 * secondControl.x
    + points.targetX
  ) / 8
  const centerY = (
    points.sourceY
    + 3 * firstControl.y
    + 3 * secondControl.y
    + points.targetY
  ) / 8
  return [
    `M${points.sourceX},${points.sourceY} C${firstControl.x},${firstControl.y} ${secondControl.x},${secondControl.y} ${points.targetX},${points.targetY}`,
    centerX,
    centerY,
  ]
}

function orderedLineProtocols(
  edgeSource: string,
  edgeTarget: string,
  directions: VisualEdgeDirection[],
  fallback: RelationProtocol[],
) {
  const reverse = directions.find((direction) => (
    direction.source === edgeTarget && direction.target === edgeSource
  ))
  const forward = directions.find((direction) => (
    direction.source === edgeSource && direction.target === edgeTarget
  ))
  const ordered = [
    ...(reverse?.protocols ?? []),
    ...(forward?.protocols ?? []),
  ]
  return [...new Set(ordered.length ? ordered : fallback)]
}

function directionLabelPlacements(
  edgeSource: string,
  edgeTarget: string,
  directions: VisualEdgeDirection[],
  points: { sourceX: number; sourceY: number; targetX: number; targetY: number },
  centerX: number,
  centerY: number,
  compact: boolean,
  zoom: number,
) {
  const dx = points.targetX - points.sourceX
  const dy = points.targetY - points.sourceY
  const length = Math.hypot(dx, dy) || 1
  const normal = { x: -dy / length, y: dx / length }
  const separated = directions.length > 1
  const safeZoom = Math.max(zoom, 0.08)
  const labelOffset = separated ? (compact ? 68 / safeZoom : 44) : 0
  const connectorOffset = separated ? (compact ? 42 / safeZoom : 28) : 0

  return directions.map((direction) => {
    const forward = direction.source === edgeSource && direction.target === edgeTarget
    const side = forward ? 'forward' : 'reverse'
    const sign = forward ? 1 : -1
    return {
      key: `${direction.source}\u0000${direction.target}`,
      direction,
      side,
      color: relationStrokeColor(direction.protocols),
      arrowAngle: Math.atan2(dy, dx) * 180 / Math.PI + (forward ? 0 : 180),
      x: centerX + normal.x * labelOffset * sign,
      y: centerY + normal.y * labelOffset * sign,
      connector: separated
        ? {
            x: centerX + normal.x * connectorOffset * sign,
            y: centerY + normal.y * connectorOffset * sign,
          }
        : null,
    }
  })
}

function getFloatingEdgeParams(
  source: InternalNode<ServiceFlowNode>,
  target: InternalNode<ServiceFlowNode>,
) {
  const sourcePoint = getNodeIntersection(source, target)
  const targetPoint = getNodeIntersection(target, source)
  return {
    sourceX: sourcePoint.x,
    sourceY: sourcePoint.y,
    targetX: targetPoint.x,
    targetY: targetPoint.y,
    sourcePosition: getEdgePosition(source, sourcePoint),
    targetPosition: getEdgePosition(target, targetPoint),
  }
}

function getNodeIntersection(
  node: InternalNode<ServiceFlowNode>,
  other: InternalNode<ServiceFlowNode>,
) {
  const width = node.measured.width ?? node.width ?? 1
  const height = node.measured.height ?? node.height ?? 1
  const otherWidth = other.measured.width ?? other.width ?? 1
  const otherHeight = other.measured.height ?? other.height ?? 1
  const center = {
    x: node.internals.positionAbsolute.x + width / 2,
    y: node.internals.positionAbsolute.y + height / 2,
  }
  const otherCenter = {
    x: other.internals.positionAbsolute.x + otherWidth / 2,
    y: other.internals.positionAbsolute.y + otherHeight / 2,
  }
  const dx = otherCenter.x - center.x
  const dy = otherCenter.y - center.y
  const boundaryRatio = Math.max(Math.abs(dx) / width, Math.abs(dy) / height)
  if (boundaryRatio === 0) return center
  const scale = 0.5 / boundaryRatio
  return {
    x: center.x + dx * scale,
    y: center.y + dy * scale,
  }
}

function getEdgePosition(
  node: InternalNode<ServiceFlowNode>,
  point: { x: number; y: number },
) {
  const width = node.measured.width ?? node.width ?? 1
  const x = node.internals.positionAbsolute.x
  const y = node.internals.positionAbsolute.y
  const tolerance = 1
  if (point.x <= x + tolerance) return Position.Left
  if (point.x >= x + width - tolerance) return Position.Right
  if (point.y <= y + tolerance) return Position.Top
  return Position.Bottom
}

function protocolLabel(protocol: RelationProtocol) {
  if (protocol === 'RABBITMQ') return 'RabbitMQ'
  if (protocol === 'MESSAGING') return 'Очередь'
  if (protocol === 'UNKNOWN') return 'Не определено'
  return protocol
}
