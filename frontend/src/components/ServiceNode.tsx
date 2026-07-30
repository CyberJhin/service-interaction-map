import { AlertTriangle, Box, CircleHelp, RadioTower } from 'lucide-react'
import { Handle, NodeToolbar, Position, type Node, type NodeProps } from '@xyflow/react'
import { useState } from 'react'
import type { RelationProtocol } from '../types/api'

export interface ServiceNodeData extends Record<string, unknown> {
  label: string
  level: number
  root: boolean
  expanded?: boolean
  resolved: boolean
  warnings: number
  width: number
  height: number
  externalProtocol?: RelationProtocol
}

export type ServiceFlowNode = Node<ServiceNodeData, 'service'>

export function ServiceNode({ data, selected }: NodeProps<ServiceFlowNode>) {
  const external = Boolean(data.externalProtocol)
  const [previewVisible, setPreviewVisible] = useState(false)
  const meta = external
    ? `Внешний ${protocolLabel(data.externalProtocol)}`
    : data.root ? 'Ключевой сервис' : data.expanded ? 'Ветка раскрыта' : `Уровень ${data.level}`

  return (
    <article
      className={`service-node ${data.root ? 'service-node--root' : ''} ${data.expanded ? 'service-node--expanded' : ''} ${selected ? 'is-selected' : ''} ${!data.resolved ? 'service-node--unresolved' : ''} ${external ? `service-node--external service-node--external-${data.externalProtocol?.toLowerCase()}` : ''}`}
      aria-label={`${external ? 'Внешний канал' : 'Сервис'} ${data.label}, уровень ${data.level}`}
      style={{ width: data.width, minHeight: data.height }}
      onMouseEnter={() => setPreviewVisible(true)}
      onMouseLeave={() => setPreviewVisible(false)}
    >
      <NodeToolbar isVisible={previewVisible} position={Position.Top} offset={12}>
        <div className="service-node-preview" role="tooltip">
          <strong>{data.label}</strong>
          <span>{meta}</span>
          {data.warnings > 0 && (
            <span className="service-node-preview__warning">
              <AlertTriangle size={14} /> Предупреждений: {data.warnings}
            </span>
          )}
        </div>
      </NodeToolbar>
      <Handle type="target" position={Position.Left} />
      <div className="service-node__icon">
        {external ? <RadioTower size={22} /> : data.resolved ? <Box size={22} /> : <CircleHelp size={22} />}
      </div>
      <div className="service-node__content">
        <strong title={data.label}>{data.label}</strong>
        <span>{meta}</span>
      </div>
      {data.warnings > 0 && (
        <span className="warning-badge" title={`${data.warnings} предупреждений`}>
          <AlertTriangle size={14} /> {data.warnings}
        </span>
      )}
      <Handle type="source" position={Position.Right} />
    </article>
  )
}

function protocolLabel(protocol?: RelationProtocol) {
  if (protocol === 'RABBITMQ') return 'RabbitMQ destination'
  if (protocol === 'KAFKA') return 'Kafka topic'
  if (protocol === 'MESSAGING') return 'очередь неизвестного брокера'
  return 'связь неизвестного типа'
}
