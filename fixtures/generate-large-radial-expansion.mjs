import { writeFile } from 'node:fs/promises'
import { fileURLToPath } from 'node:url'
import { dirname, join } from 'node:path'
import { strToU8, zipSync } from '../frontend/node_modules/fflate/esm/index.mjs'

const rootService = 'large-root-service'
const neighborCount = 30
const childCount = 6
const fixtureDirectory = dirname(fileURLToPath(import.meta.url))
const outputPath = join(fixtureDirectory, 'large-radial-expansion.zip')
const entries = {}
const neighbors = Array.from(
  { length: neighborCount },
  (_, index) => `neighbor-service-${String(index + 1).padStart(2, '0')}`,
)
const children = Array.from(
  { length: childCount },
  (_, index) => `expanded-child-service-${String(index + 1).padStart(2, '0')}`,
)

entries[`${rootService}/config.yaml`] = strToU8(config(rootService, neighbors))
neighbors.forEach((serviceId, index) => {
  entries[`${serviceId}/config.yaml`] = strToU8(
    config(serviceId, index === 0 ? children : []),
  )
})
children.forEach((serviceId) => {
  entries[`${serviceId}/config.yaml`] = strToU8(config(serviceId, []))
})
entries['fixture-info.txt'] = strToU8([
  'Large radial expansion fixture for Service Interaction Map',
  `Root service: ${rootService}`,
  `First-level neighbors: ${neighborCount}`,
  `Children of ${neighbors[0]}: ${childCount}`,
  '',
  'Open the graph with depth 1 and expand neighbor-service-01.',
  'Expected result: stable first-level positions and a local second-level fan.',
  '',
].join('\n'))

await writeFile(outputPath, zipSync(entries, { level: 9 }))
console.log(outputPath)

function config(serviceId, integrations) {
  return [
    'spring:',
    '  application:',
    `    name: ${serviceId}`,
    ...(integrations.length
      ? [
          'integration:',
          ...integrations.flatMap((targetId) => [
            `  ${targetId}:`,
            `    base-url: \${${targetId.replaceAll('-', '_').toUpperCase()}_URL}`,
          ]),
        ]
      : []),
    '',
  ].join('\n')
}
