import { writeFile } from 'node:fs/promises'
import { fileURLToPath } from 'node:url'
import { dirname, join } from 'node:path'
import { strToU8, zipSync } from '../frontend/node_modules/fflate/esm/index.mjs'

const primaryHub = 'large-hub-a-service'
const secondaryHub = 'large-hub-b-service'
const neighborCount = 30
const fixtureDirectory = dirname(fileURLToPath(import.meta.url))
const outputPath = join(fixtureDirectory, 'dual-large-radial-hubs.zip')
const entries = {}
const primaryNeighbors = serviceIds('hub-a-neighbor-service', neighborCount)
const secondaryNeighbors = serviceIds('hub-b-neighbor-service', neighborCount)

entries[`${primaryHub}/config.yaml`] = strToU8(
  config(primaryHub, [...primaryNeighbors, secondaryHub]),
)
entries[`${secondaryHub}/config.yaml`] = strToU8(
  config(secondaryHub, secondaryNeighbors),
)
for (const serviceId of [...primaryNeighbors, ...secondaryNeighbors]) {
  entries[`${serviceId}/config.yaml`] = strToU8(config(serviceId, []))
}
entries['fixture-info.txt'] = strToU8([
  'Two connected dense hubs fixture for Service Interaction Map',
  `Primary hub: ${primaryHub}`,
  `Primary hub neighbors: ${neighborCount}`,
  `Secondary hub: ${secondaryHub}`,
  `Secondary hub neighbors: ${neighborCount}`,
  '',
  `Open ${primaryHub} with depth 1, then expand ${secondaryHub}.`,
  'Expected result: two connected local fans with 62 services and 61 relations.',
  '',
].join('\n'))

await writeFile(outputPath, zipSync(entries, {
  level: 9,
  mtime: new Date('2020-01-01T00:00:00Z'),
}))
console.log(outputPath)

function serviceIds(prefix, count) {
  return Array.from(
    { length: count },
    (_, index) => `${prefix}-${String(index + 1).padStart(2, '0')}`,
  )
}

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
