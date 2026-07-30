import type { RelationProtocol } from '../types/api'

const colors: Record<RelationProtocol, string> = {
  REST: '#367ee9',
  KAFKA: '#dc6f1b',
  RABBITMQ: '#27984a',
  MESSAGING: '#7657c8',
  UNKNOWN: '#7b8497',
}

export function protocolColor(protocol: RelationProtocol) {
  return colors[protocol]
}

export function relationStrokeColor(protocols: RelationProtocol[]) {
  const primary = protocols.includes('KAFKA')
    ? 'KAFKA'
    : protocols.includes('RABBITMQ')
      ? 'RABBITMQ'
      : protocols.includes('REST')
        ? 'REST'
        : protocols.includes('MESSAGING')
          ? 'MESSAGING'
          : 'UNKNOWN'
  return protocolColor(primary)
}
