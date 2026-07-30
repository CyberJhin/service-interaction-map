import { writeFile } from 'node:fs/promises'
import { fileURLToPath } from 'node:url'
import { dirname, join } from 'node:path'
import { strToU8, zipSync } from '../frontend/node_modules/fflate/esm/index.mjs'

const serviceCount = 20
const rootService = 'application-service'
const fixtureDirectory = dirname(fileURLToPath(import.meta.url))
const outputPath = join(fixtureDirectory, 'stress-20-bidirectional.zip')
const entries = {}

const services = Array.from(
  { length: serviceCount },
  (_, index) => `bidirectional-service-${String(index + 1).padStart(2, '0')}`,
)

entries[`${rootService}/config.yaml`] = strToU8(rootConfig(services))

services.forEach((service) => {
  entries[`${service}/config.yaml`] = strToU8(leafConfig(service))
})

entries['fixture-info.txt'] = strToU8([
  'Stress fixture for Service Interaction Map',
  `Root service: ${rootService}`,
  `Neighbor services: ${serviceCount}`,
  'Expected directed relations: 40',
  'Expected visual UI edges after grouping: 20',
  '',
  'For every neighbor:',
  '  application-service -> neighbor: REST + RabbitMQ',
  '  neighbor -> application-service: REST + Kafka',
  '',
].join('\n'))

await writeFile(outputPath, zipSync(entries, { level: 9 }))
console.log(outputPath)

function rootConfig(neighbors) {
  const bindings = neighbors.flatMap((service) => [
    `        to-${service}-out-0:`,
    `          destination: stress.${service}.commands`,
    '          binder: rabbit',
    `        from-${service}-in-0:`,
    `          destination: stress.${service}.events`,
    '          binder: kafka',
    '          group: application-service',
  ]).join('\n')

  const integrations = neighbors.flatMap((service) => [
    `  ${service}:`,
    `    base-url: \${${service.toUpperCase().replaceAll('-', '_')}_URL}`,
  ]).join('\n')

  return `spring:
  application:
    name: ${rootService}
  cloud:
    stream:
      binders:
        rabbit:
          type: rabbit
        kafka:
          type: kafka
      bindings:
${bindings}
integration:
${integrations}
`
}

function leafConfig(service) {
  return `spring:
  application:
    name: ${service}
  cloud:
    stream:
      binders:
        rabbit:
          type: rabbit
        kafka:
          type: kafka
      bindings:
        from-root-in-0:
          destination: stress.${service}.commands
          binder: rabbit
          group: ${service}
        to-root-out-0:
          destination: stress.${service}.events
          binder: kafka
integration:
  ${rootService}:
    base-url: \${APPLICATION_SERVICE_URL}
`
}
