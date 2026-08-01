import { resolve } from 'node:path'
import { expect, test } from '@playwright/test'
import type { GraphResponse } from '../src/types/api'

const primaryHub = 'commerce-hub-service'
const secondaryHub = 'fulfillment-hub-service'
const archivePath = resolve(
  process.cwd(),
  '../fixtures/rich-cross-cluster-demo.zip',
)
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

test('imports and displays diverse local, reciprocal and cross-cluster relations', async ({ page }) => {
  await page.setViewportSize({ width: 1440, height: 900 })
  const catalogId = await uploadCatalog(page)
  const graph = await page.request.get(
    `/api/v1/catalogs/${catalogId}/graph?root=${primaryHub}`
    + '&depth=3&direction=BOTH&protocols=REST,KAFKA,RABBITMQ,MESSAGING'
    + '&includeUnresolved=true&includeSelfLoops=false',
  ).then((response) => response.json() as Promise<GraphResponse>)

  expectEdge(graph, primaryHub, secondaryHub, ['REST', 'KAFKA'])
  expectEdge(graph, secondaryHub, primaryHub, ['RABBITMQ'])
  expectEdge(graph, 'order-service', 'inventory-service', ['REST', 'KAFKA'])
  expectEdge(graph, 'inventory-service', 'order-service', ['RABBITMQ'])
  expectEdge(graph, 'tracking-service', 'customer-service', ['REST', 'KAFKA'])
  expectEdge(graph, 'loyalty-service', 'delivery-options-service', ['MESSAGING'])
  expect(graph.nodes.find(
    (node) => node.id === 'external:messaging:kafka:partner.shipment.exported',
  )?.resolved).toBe(false)
  expect(graph.nodes.find(
    (node) => node.id === 'external:messaging:rabbitmq:partner.fraud.decisions',
  )?.resolved).toBe(false)

  await page.goto(
    `/catalogs/${catalogId}/map?root=${primaryHub}&depth=2`
    + '&direction=BOTH&protocols=REST,KAFKA,RABBITMQ,MESSAGING&layout=RADIAL',
  )
  await page.locator('.service-node').first().waitFor()
  await page.locator('.map-state').waitFor({ state: 'detached' }).catch(() => undefined)
  await page.getByRole('button', { name: 'Вписать карту' }).click()

  await expect(page.locator(`.react-flow__node[data-id="${secondaryHub}"]`)).toBeVisible()
  await expect(page.locator('.service-node')).toHaveCount(41)
  await expect(page.locator(
    '.edge-label[data-source="order-service"][data-target="inventory-service"]',
  )).toHaveAttribute('data-protocols', 'REST,KAFKA')
  await expect(page.locator(
    '.edge-label[data-source="loyalty-service"][data-target="delivery-options-service"]',
  )).toHaveAttribute('data-protocols', 'MESSAGING')

  const positions = await graphPositions(page, [primaryHub, secondaryHub, ...secondaryServices])
  const rootCenter = centerPoint(positions[primaryHub])
  const secondaryCenter = centerPoint(positions[secondaryHub])
  const meanDistanceToSecondary = secondaryServices.reduce((sum, nodeId) => (
    sum + pointDistance(centerPoint(positions[nodeId]), secondaryCenter)
  ), 0) / secondaryServices.length
  const meanDistanceToRoot = secondaryServices.reduce((sum, nodeId) => (
    sum + pointDistance(centerPoint(positions[nodeId]), rootCenter)
  ), 0) / secondaryServices.length

  expect(meanDistanceToSecondary).toBeLessThan(meanDistanceToRoot / 2)
  expect(await nodeOverlaps(page)).toEqual([])
  await expect(page.locator('.layout-warning--error')).toHaveCount(0)
})

function expectEdge(
  graph: GraphResponse,
  source: string,
  target: string,
  protocols: GraphResponse['edges'][number]['protocols'],
) {
  const actual = graph.edges.find(
    (edge) => edge.source === source && edge.target === target,
  )?.protocols
  expect(actual?.slice().sort()).toEqual(protocols.slice().sort())
}

async function uploadCatalog(page: import('@playwright/test').Page) {
  await page.goto('/catalogs/new')
  await page.locator('input[type=file]').setInputFiles(archivePath)
  await page.getByLabel('Название каталога необязательно')
    .fill('Rich cross-cluster relations demo')
  await page.getByRole('button', { name: 'Построить карту' }).click()
  await page.waitForURL(/\/catalogs\/catalog-.*\/map/)
  const catalogId = page.url().match(/\/catalogs\/([^/]+)\//)?.[1]
  expect(catalogId).toBeTruthy()
  return catalogId as string
}

async function graphPositions(
  page: import('@playwright/test').Page,
  nodeIds: string[],
) {
  return page.evaluate((requestedIds) => Object.fromEntries(
    requestedIds.map((nodeId) => {
      const node = document.querySelector<HTMLElement>(
        `.react-flow__node[data-id="${nodeId}"]`,
      )
      const match = node?.style.transform.match(
        /translate\(([-\d.]+)px,\s*([-\d.]+)px\)/,
      )
      return [
        nodeId,
        {
          x: Number(match?.[1]),
          y: Number(match?.[2]),
          width: Number.parseFloat(node?.style.width ?? '0'),
          height: Number.parseFloat(node?.style.height ?? '0'),
        },
      ]
    }),
  ), nodeIds) as Promise<Record<string, {
    x: number
    y: number
    width: number
    height: number
  }>>
}

function centerPoint(position: {
  x: number
  y: number
  width: number
  height: number
}) {
  return {
    x: position.x + position.width / 2,
    y: position.y + position.height / 2,
  }
}

function pointDistance(
  left: { x: number; y: number },
  right: { x: number; y: number },
) {
  return Math.hypot(left.x - right.x, left.y - right.y)
}

async function nodeOverlaps(page: import('@playwright/test').Page) {
  return page.locator('.react-flow__node').evaluateAll((nodes) => {
    const boxes = nodes.map((node) => {
      const rectangle = node.getBoundingClientRect()
      return {
        id: (node as HTMLElement).dataset.id,
        left: rectangle.left,
        right: rectangle.right,
        top: rectangle.top,
        bottom: rectangle.bottom,
      }
    })
    return boxes.flatMap((left, leftIndex) => (
      boxes.slice(leftIndex + 1).flatMap((right) => {
        const overlapWidth = Math.min(left.right, right.right)
          - Math.max(left.left, right.left)
        const overlapHeight = Math.min(left.bottom, right.bottom)
          - Math.max(left.top, right.top)
        return overlapWidth > 2 && overlapHeight > 2
          ? [{ left: left.id, right: right.id }]
          : []
      })
    ))
  })
}
