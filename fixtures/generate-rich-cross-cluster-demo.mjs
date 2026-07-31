import { writeFile } from 'node:fs/promises'
import { fileURLToPath } from 'node:url'
import { dirname, join } from 'node:path'
import { strToU8, zipSync } from '../frontend/node_modules/fflate/esm/index.mjs'

const primaryHub = 'commerce-hub-service'
const secondaryHub = 'fulfillment-hub-service'
const fixtureDirectory = dirname(fileURLToPath(import.meta.url))
const outputPath = join(fixtureDirectory, 'rich-cross-cluster-demo.zip')

const primaryServices = [
  'account-service',
  'audit-service',
  'billing-service',
  'catalog-service',
  'customer-service',
  'discount-service',
  'fraud-service',
  'invoice-service',
  'loyalty-service',
  'notification-service',
  'order-service',
  'payment-service',
  'pricing-service',
  'profile-service',
  'promotion-service',
  'recommendation-service',
  'returns-service',
  'tax-service',
]

const secondaryServices = [
  'carrier-service',
  'courier-service',
  'delivery-options-service',
  'dispatch-service',
  'export-service',
  'inventory-service',
  'label-service',
  'packaging-service',
  'procurement-service',
  'route-service',
  'shipment-service',
  'supplier-service',
  'tracking-service',
  'transport-service',
  'warehouse-service',
  'weight-service',
  'yard-service',
  'zone-service',
]

const services = new Map(
  [primaryHub, secondaryHub, ...primaryServices, ...secondaryServices]
    .map((serviceId) => [serviceId, { restTargets: [], bindings: [] }]),
)

// Two local stars: the second one is intentionally opened progressively from the UI.
for (const target of [...primaryServices, secondaryHub, 'external-risk-platform']) {
  addRest(primaryHub, target)
}
for (const target of [...secondaryServices, 'external-carrier-platform']) {
  addRest(secondaryHub, target)
}

// Reverse calls inside each cluster.
for (const source of ['account-service', 'billing-service', 'order-service', 'returns-service']) {
  addRest(source, primaryHub)
}
for (const source of ['inventory-service', 'shipment-service', 'tracking-service', 'warehouse-service']) {
  addRest(source, secondaryHub)
}

// Cross-cluster REST links. These must stay cross-links, not redefine branch ownership.
addRest('order-service', 'inventory-service')
addRest('billing-service', 'warehouse-service')
addRest('tracking-service', 'customer-service')
addRest('returns-service', 'shipment-service')

// Known brokers, generic messaging, reciprocal directions and multi-protocol pairs.
addChannel('KAFKA', primaryHub, 'fraud-service', 'commerce.risk.requested', 'risk-request')
addChannel('KAFKA', 'order-service', 'inventory-service', 'orders.inventory.reserve', 'inventory-reserve')
addChannel('KAFKA', 'tracking-service', 'customer-service', 'delivery.status.changed', 'delivery-status')
addChannel('KAFKA', primaryHub, secondaryHub, 'commerce.fulfillment.requested', 'fulfillment-request')

addChannel('RABBITMQ', primaryHub, 'notification-service', 'commerce.notification.commands', 'notification-command')
addChannel('RABBITMQ', 'billing-service', 'payment-service', 'billing.payment.commands', 'payment-command')
addChannel('RABBITMQ', secondaryHub, 'shipment-service', 'fulfillment.shipment.commands', 'shipment-command')
addChannel('RABBITMQ', 'warehouse-service', 'pricing-service', 'warehouse.price.events', 'warehouse-price')
addChannel('RABBITMQ', 'inventory-service', 'order-service', 'inventory.reservation.events', 'reservation-event')
addChannel('RABBITMQ', secondaryHub, primaryHub, 'fulfillment.commerce.events', 'commerce-event')

addChannel('MESSAGING', primaryHub, 'audit-service', 'commerce.audit.events', 'audit-event')
addChannel('MESSAGING', 'loyalty-service', 'delivery-options-service', 'loyalty.delivery.preferences', 'delivery-preference')
addChannel('MESSAGING', 'procurement-service', 'catalog-service', 'supplier.catalog.updates', 'catalog-update')

// One-sided bindings demonstrate unresolved external participants on the graph.
addBinding('shipment-service', {
  name: 'partner-shipment-exported-out-0',
  destination: 'partner.shipment.exported',
  protocol: 'KAFKA',
  direction: 'out',
})
addBinding('fraud-service', {
  name: 'partner-fraud-decision-in-0',
  destination: 'partner.fraud.decisions',
  protocol: 'RABBITMQ',
  direction: 'in',
})

const entries = {}
for (const [serviceId, definition] of services) {
  entries[`${serviceId}/config.yaml`] = strToU8(config(serviceId, definition))
}
entries['fixture-info.txt'] = strToU8([
  'Rich cross-cluster demo for Service Interaction Map',
  `Primary hub: ${primaryHub}`,
  `Primary local services: ${primaryServices.length}`,
  `Secondary hub: ${secondaryHub}`,
  `Secondary local services: ${secondaryServices.length}`,
  '',
  `Open ${primaryHub} at depth 1, then expand ${secondaryHub}.`,
  'The graph demonstrates:',
  '  - local and cross-cluster REST relations;',
  '  - Kafka, RabbitMQ and generic Messaging destinations;',
  '  - reciprocal A -> B and B -> A directions;',
  '  - several protocols grouped on the same service pair;',
  '  - unresolved external messaging participants and unresolved REST diagnostics;',
  '  - cross-links that must not move secondary services out of their hub sector.',
  '',
  'Useful pairs to inspect:',
  '  commerce-hub-service <-> fulfillment-hub-service: REST + Kafka / RabbitMQ;',
  '  order-service <-> inventory-service: REST + Kafka / RabbitMQ;',
  '  tracking-service -> customer-service: REST + Kafka;',
  '  loyalty-service -> delivery-options-service: generic Messaging.',
  '',
].join('\n'))

await writeFile(outputPath, zipSync(entries, {
  level: 9,
  mtime: new Date('2020-01-01T00:00:00Z'),
}))
console.log(outputPath)

function addRest(source, target) {
  services.get(source)?.restTargets.push(target)
}

function addChannel(protocol, source, target, destination, key) {
  addBinding(source, {
    name: `${key}-out-0`,
    destination,
    protocol,
    direction: 'out',
  })
  addBinding(target, {
    name: `${key}-in-0`,
    destination,
    protocol,
    direction: 'in',
  })
}

function addBinding(serviceId, binding) {
  const definition = services.get(serviceId)
  if (!definition) throw new Error(`Unknown fixture service: ${serviceId}`)
  definition.bindings.push(binding)
}

function config(serviceId, definition) {
  const lines = [
    'spring:',
    '  application:',
    `    name: ${serviceId}`,
  ]
  if (definition.bindings.length) {
    lines.push(
      '  cloud:',
      '    stream:',
      '      binders:',
      '        kafka:',
      '          type: kafka',
      '        rabbit:',
      '          type: rabbit',
      '      bindings:',
    )
    for (const binding of definition.bindings) {
      lines.push(
        `        ${binding.name}:`,
        `          destination: ${binding.destination}`,
      )
      if (binding.protocol === 'KAFKA') lines.push('          binder: kafka')
      if (binding.protocol === 'RABBITMQ') lines.push('          binder: rabbit')
      if (binding.direction === 'in') lines.push(`          group: ${serviceId}`)
    }
  }
  if (definition.restTargets.length) {
    lines.push('integration:')
    for (const target of [...new Set(definition.restTargets)].sort()) {
      lines.push(
        `  ${target}:`,
        `    base-url: \${${target.replaceAll('-', '_').toUpperCase()}_URL}`,
      )
    }
  }
  lines.push('')
  return lines.join('\n')
}
