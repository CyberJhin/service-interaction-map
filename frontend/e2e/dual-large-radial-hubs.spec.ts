import { resolve } from 'node:path'
import { expect, test } from '@playwright/test'

const primaryHub = 'large-hub-a-service'
const secondaryHub = 'large-hub-b-service'
const archivePath = resolve(
  process.cwd(),
  '../fixtures/dual-large-radial-hubs.zip',
)
const primaryNeighbors = serviceIds('hub-a-neighbor-service', 30)
const secondaryNeighbors = serviceIds('hub-b-neighbor-service', 30)

test('keeps two connected dense hubs usable after expanding the second hub', async ({ page }) => {
  await page.setViewportSize({ width: 1280, height: 720 })
  const catalogId = await uploadCatalog(page)
  await page.goto(
    `/catalogs/${catalogId}/map?root=${primaryHub}&depth=1`
    + '&direction=BOTH&protocols=REST&layout=RADIAL',
  )
  await page.locator('.service-node').first().waitFor()
  await page.locator('.map-state').waitFor({ state: 'detached' }).catch(() => undefined)

  await expect(page.locator('.service-node')).toHaveCount(32)
  await expect(page.locator('.react-flow__edge')).toHaveCount(31)
  const initialPositions = await graphPositions(page, [
    primaryHub,
    secondaryHub,
    ...primaryNeighbors,
  ])

  await page.locator(`.react-flow__node[data-id="${secondaryHub}"]`).click()
  await page.getByRole('button', { name: 'Раскрыть соседей', exact: true }).click()
  await expect(page.getByRole('status')).toContainText('30 новых сервисов')
  await expect(page.locator('.service-node')).toHaveCount(62)
  await expect(page.locator('.react-flow__edge')).toHaveCount(61)
  await page.locator('.map-state').waitFor({ state: 'detached' }).catch(() => undefined)
  await page.getByRole('button', { name: 'Закрыть детали' }).click()
  await page.getByRole('button', { name: 'Вписать карту' }).click()

  const expandedPositions = await graphPositions(page, [
    primaryHub,
    secondaryHub,
    ...primaryNeighbors,
    ...secondaryNeighbors,
  ])
  for (const nodeId of [primaryHub, ...primaryNeighbors]) {
    expect(expandedPositions[nodeId]).toEqual(initialPositions[nodeId])
  }
  expect(centerRadius(expandedPositions[secondaryHub]))
    .toBeGreaterThan(Math.max(...primaryNeighbors.map(
      (nodeId) => centerRadius(expandedPositions[nodeId]),
    )))
  const secondaryHubCenter = centerPoint(expandedPositions[secondaryHub])
  const primaryHubCenter = centerPoint(expandedPositions[primaryHub])
  const meanSecondaryDistance = secondaryNeighbors.reduce((sum, nodeId) => (
    sum + pointDistance(centerPoint(expandedPositions[nodeId]), secondaryHubCenter)
  ), 0) / secondaryNeighbors.length
  const meanRootDistance = secondaryNeighbors.reduce((sum, nodeId) => (
    sum + pointDistance(centerPoint(expandedPositions[nodeId]), primaryHubCenter)
  ), 0) / secondaryNeighbors.length
  expect(meanSecondaryDistance).toBeLessThan(meanRootDistance / 2)

  await expect.poll(() => nodesOutsideCanvas(page)).toEqual([])
  expect(await nodeOverlaps(page)).toEqual([])
  expect(await unrelatedEdgeCrossings(page)).toEqual([])
  await expect(page.locator('.layout-warning--error')).toHaveCount(0)
  expect(new URL(page.url()).searchParams.get('root')).toBe(primaryHub)
  expect(new URL(page.url()).searchParams.get('expanded')).toBe(secondaryHub)
})

async function uploadCatalog(page: import('@playwright/test').Page) {
  await page.goto('/catalogs/new')
  await page.locator('input[type=file]').setInputFiles(archivePath)
  await page.getByLabel('Название каталога необязательно')
    .fill('Two connected dense hubs')
  await page.getByRole('button', { name: 'Построить карту' }).click()
  await page.waitForURL(/\/catalogs\/catalog-.*\/map/)
  const catalogId = page.url().match(/\/catalogs\/([^/]+)\//)?.[1]
  expect(catalogId).toBeTruthy()
  return catalogId
}

function serviceIds(prefix: string, count: number) {
  return Array.from(
    { length: count },
    (_, index) => `${prefix}-${String(index + 1).padStart(2, '0')}`,
  )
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
  ), nodeIds)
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

function centerRadius(position: Parameters<typeof centerPoint>[0]) {
  const center = centerPoint(position)
  return Math.hypot(center.x, center.y)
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

async function nodesOutsideCanvas(page: import('@playwright/test').Page) {
  return page.evaluate(() => {
    const canvas = document.querySelector<HTMLElement>('.react-flow')
      ?.getBoundingClientRect()
    if (!canvas) return ['missing-canvas']
    return [...document.querySelectorAll<HTMLElement>('.react-flow__node')]
      .flatMap((node) => {
        const box = node.getBoundingClientRect()
        return (
          box.left >= canvas.left - 1
          && box.right <= canvas.right + 1
          && box.top >= canvas.top - 1
          && box.bottom <= canvas.bottom + 1
        )
          ? []
          : [node.dataset.id ?? 'missing-node-id']
      })
  })
}

async function unrelatedEdgeCrossings(page: import('@playwright/test').Page) {
  return page.evaluate(() => {
    const nodeRectangles = new Map(
      [...document.querySelectorAll<HTMLElement>('.react-flow__node')]
        .map((node) => {
          const rectangle = node.getBoundingClientRect()
          return [
            node.dataset.id ?? '',
            {
              left: rectangle.left + 2,
              right: rectangle.right - 2,
              top: rectangle.top + 2,
              bottom: rectangle.bottom - 2,
            },
          ]
        }),
    )
    return [...document.querySelectorAll<SVGGElement>('.react-flow__edge')]
      .flatMap((edge) => {
        const edgeId = edge.dataset.id ?? ''
        const endpoints = new Set(edgeId.replace(/^pair:/, '').split('::'))
        const path = edge.querySelector<SVGPathElement>('.react-flow__edge-path')
        const matrix = path?.getScreenCTM()
        if (!path || !matrix) return [{ edgeId, nodeId: 'missing-path' }]
        const length = path.getTotalLength()
        const hits = new Set<string>()
        for (let index = 1; index < 100; index += 1) {
          const point = path.getPointAtLength(length * index / 100)
          const screenPoint = new DOMPoint(point.x, point.y).matrixTransform(matrix)
          nodeRectangles.forEach((rectangle, nodeId) => {
            if (
              !endpoints.has(nodeId)
              && screenPoint.x > rectangle.left
              && screenPoint.x < rectangle.right
              && screenPoint.y > rectangle.top
              && screenPoint.y < rectangle.bottom
            ) hits.add(nodeId)
          })
        }
        return [...hits].map((nodeId) => ({ edgeId, nodeId }))
      })
  })
}
