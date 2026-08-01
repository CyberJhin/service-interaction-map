import { resolve } from 'node:path'
import { expect, test } from '@playwright/test'

const rootId = 'large-root-service'
const archivePath = resolve(
  process.cwd(),
  '../fixtures/large-radial-expansion.zip',
)
const firstLevelIds = Array.from(
  { length: 30 },
  (_, index) => `neighbor-service-${String(index + 1).padStart(2, '0')}`,
)
const childIds = Array.from(
  { length: 6 },
  (_, index) => `expanded-child-service-${String(index + 1).padStart(2, '0')}`,
)

test('keeps a dense first level stable and reveals an expanded branch', async ({ page }) => {
  await page.setViewportSize({ width: 1440, height: 900 })
  let graphRequestCount = 0
  page.on('request', (request) => {
    if (/\/api\/v1\/catalogs\/[^/]+\/graph\?/.test(request.url())) {
      graphRequestCount += 1
    }
  })
  const catalogId = await uploadLargeCatalog(page)
  await page.goto(
    `/catalogs/${catalogId}/map?root=${rootId}&depth=1`
    + '&direction=BOTH&protocols=REST&layout=RADIAL',
  )
  await page.locator('.service-node').first().waitFor()
  await page.locator('.map-state').waitFor({ state: 'detached' }).catch(() => undefined)

  await expect(page.locator('.service-node')).toHaveCount(31)
  await expect(page.locator('.react-flow__edge')).toHaveCount(30)
  const initialPositions = await graphPositions(page, [rootId, ...firstLevelIds])
  const initialRadii = centerRadii(initialPositions, rootId, firstLevelIds)
  expect(new Set(initialRadii.map(Math.round)).size).toBe(2)
  expect(Math.max(...initialRadii)).toBeLessThan(1_100)
  expect(await nodeOverlaps(page)).toEqual([])

  await page.locator(`.react-flow__node[data-id="${firstLevelIds[0]}"]`).click()
  await page.getByRole('button', { name: 'Раскрыть соседей', exact: true }).click()
  await expect(page.getByRole('status')).toContainText('6 новых сервисов')
  await page.getByRole('button', { name: 'Закрыть уведомление' }).click()
  await expect(page.locator('.service-node')).toHaveCount(37)
  await expect(page.locator('.react-flow__edge')).toHaveCount(36)
  await page.locator('.map-state').waitFor({ state: 'detached' }).catch(() => undefined)
  await page.getByRole('button', { name: 'Закрыть детали' }).click()

  const requestsBeforeSearch = graphRequestCount
  const mapSearch = page.getByRole('combobox', { name: 'Сервис на карте' })
  await mapSearch.pressSequentially('expanded-child-service-06')
  await expect(page.getByRole('option', {
    name: /expanded-child-service-06/,
  })).toBeVisible()
  expect(new URL(page.url()).searchParams.has('search')).toBe(false)
  expect(new URL(page.url()).searchParams.get('root')).toBe(rootId)
  expect(graphRequestCount).toBe(requestsBeforeSearch)

  await page.getByRole('option', { name: /expanded-child-service-06/ }).click()
  await expect(page.getByRole('heading', {
    name: 'expanded-child-service-06',
  })).toBeVisible()
  await expect(page.locator('.service-node')).toHaveCount(37)
  expect(new URL(page.url()).searchParams.get('root')).toBe(rootId)
  expect(graphRequestCount).toBe(requestsBeforeSearch)
  await page.getByRole('button', { name: 'Закрыть детали' }).click()

  await mapSearch.fill('')
  await expect(page.locator('#map-service-options [role="option"]')).toHaveCount(37)

  await page.getByRole('button', { name: 'Скрыть neighbor-service-29' }).click()
  await expect(mapSearch).toHaveAttribute('aria-expanded', 'true')
  await expect.poll(() => new URL(page.url()).searchParams.get('hidden'))
    .toBe('neighbor-service-29')
  await expect(page.locator('.service-node')).toHaveCount(36)

  await page.getByRole('button', { name: 'Скрыть neighbor-service-30' }).click()
  await expect(mapSearch).toHaveAttribute('aria-expanded', 'true')
  await expect.poll(() => new URL(page.url()).searchParams.get('hidden'))
    .toBe('neighbor-service-29,neighbor-service-30')
  await expect(page.locator('.service-node')).toHaveCount(35)

  await page.getByRole('button', { name: 'Вернуть neighbor-service-29 на карту' }).click()
  await expect(mapSearch).toHaveAttribute('aria-expanded', 'true')
  await expect.poll(() => new URL(page.url()).searchParams.get('hidden'))
    .toBe('neighbor-service-30')
  await expect(page.locator('.service-node')).toHaveCount(36)

  await page.getByRole('button', { name: 'Вернуть neighbor-service-30 на карту' }).click()
  await expect(mapSearch).toHaveAttribute('aria-expanded', 'true')
  await expect.poll(() => new URL(page.url()).searchParams.get('hidden')).toBeNull()
  await expect(page.locator('.service-node')).toHaveCount(37)
  await expect(page.getByRole('heading', { name: 'neighbor-service-30' })).toBeVisible()
  expect(graphRequestCount).toBe(requestsBeforeSearch)

  await mapSearch.press('Escape')
  await expect(page.getByRole('button', { name: 'Закрыть детали' })).toBeVisible()
  await page.getByRole('button', { name: 'Закрыть детали' }).click()
  await page.getByRole('button', { name: 'Вписать карту' }).click()

  const expandedPositions = await graphPositions(page, [
    rootId,
    ...firstLevelIds,
    ...childIds,
  ])
  for (const nodeId of [rootId, ...firstLevelIds]) {
    expect(expandedPositions[nodeId]).toEqual(initialPositions[nodeId])
  }

  const outerFirstLevelRadius = Math.max(...initialRadii)
  const expandedRadii = centerRadii(expandedPositions, rootId, childIds)
  expect(Math.min(...expandedRadii)).toBeGreaterThan(outerFirstLevelRadius)
  expect(await nodeOverlaps(page)).toEqual([])
  expect(await unrelatedEdgeCrossings(page)).toEqual([])
  await expect.poll(() => nodesOutsideCanvas(page)).toEqual([])
  await expect(page.locator('.layout-warning--error')).toHaveCount(0)
  await expect(page.getByText(
    'На одном уровне много сервисов. Layered layout может быть читаемее.',
    { exact: true },
  )).toHaveCount(0)
  await expect(page).toHaveScreenshot('large-radial-expanded-1440x900.png', {
    fullPage: true,
  })

  const zoomIn = page.getByRole('button', { name: 'Zoom In' })
  await zoomIn.click()
  await zoomIn.click()
  await zoomIn.click()
  expect((await nodesOutsideCanvas(page)).length).toBeGreaterThan(0)

  await page.getByRole('button', { name: '2', exact: true }).click()
  await expect(page).toHaveURL(/depth=2/)
  await expect(page.locator('.service-node')).toHaveCount(37)
  await page.locator('.map-state').waitFor({ state: 'detached' }).catch(() => undefined)
  await expect.poll(() => nodesOutsideCanvas(page)).toEqual([])
})

async function uploadLargeCatalog(page: import('@playwright/test').Page) {
  await page.goto('/catalogs/new')
  await page.locator('input[type=file]').setInputFiles(archivePath)
  await page.getByLabel('Название каталога необязательно').fill('Large radial expansion')
  await page.getByRole('button', { name: 'Построить карту' }).click()
  await page.waitForURL(/\/catalogs\/catalog-.*\/map/)
  const catalogId = page.url().match(/\/catalogs\/([^/]+)\//)?.[1]
  expect(catalogId).toBeTruthy()
  return catalogId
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

function centerRadii(
  positions: Awaited<ReturnType<typeof graphPositions>>,
  centerId: string,
  nodeIds: string[],
) {
  const center = positions[centerId]
  const centerX = center.x + center.width / 2
  const centerY = center.y + center.height / 2
  return nodeIds.map((nodeId) => {
    const node = positions[nodeId]
    return Math.hypot(
      node.x + node.width / 2 - centerX,
      node.y + node.height / 2 - centerY,
    )
  })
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
        const overlapWidth = Math.min(left.right, right.right) - Math.max(left.left, right.left)
        const overlapHeight = Math.min(left.bottom, right.bottom) - Math.max(left.top, right.top)
        return overlapWidth > 2 && overlapHeight > 2
          ? [{ left: left.id, right: right.id }]
          : []
      })
    ))
  })
}

async function nodesOutsideCanvas(page: import('@playwright/test').Page) {
  return page.evaluate(() => {
    const canvas = document.querySelector<HTMLElement>('.react-flow')?.getBoundingClientRect()
    if (!canvas) return ['missing-canvas']
    return [...document.querySelectorAll<HTMLElement>('.react-flow__node')].flatMap((node) => {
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
      [...document.querySelectorAll<HTMLElement>('.react-flow__node')].map((node) => {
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
    return [...document.querySelectorAll<SVGGElement>('.react-flow__edge')].flatMap((edge) => {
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
