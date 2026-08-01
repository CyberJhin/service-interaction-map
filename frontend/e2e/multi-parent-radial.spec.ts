import { resolve } from 'node:path'
import { expect, test } from '@playwright/test'

const archivePath = resolve(
  process.cwd(),
  '../fixtures/multi-parent-radial-demo.zip',
)

test('keeps multi-parent branches together and routes edges around unrelated cards', async ({ page }) => {
  const catalogId = await importDemoCatalog(page, 'Multi-parent radial')
  await page.goto(
    `/catalogs/${catalogId}/map?root=graph-entry-service&depth=5`
    + '&direction=BOTH&protocols=REST%2CKAFKA%2CRABBITMQ%2CMESSAGING&layout=RADIAL',
  )
  await page.locator('.service-node').first().waitFor()
  await page.locator('.map-state').waitFor({ state: 'detached' }).catch(() => undefined)

  await expect(page.locator('.service-node')).toHaveCount(12)
  await expect(page.locator('.react-flow__edge')).toHaveCount(15)
  await expect(page.locator('.layout-warning--error')).toHaveCount(0)

  const inventoryParents = page.locator(
    '.edge-label--full[data-target="inventory-service"]',
  )
  await expect(inventoryParents).toHaveCount(3)
  expect((await inventoryParents.evaluateAll((labels) => (
    labels.map((label) => (label as HTMLElement).dataset.source).sort()
  )))).toEqual(['billing-service', 'customer-service', 'order-service'])
  const supplierParents = page.locator(
    '.edge-label--full[data-target="supplier-service"]',
  )
  await expect(supplierParents).toHaveCount(2)

  const crossings = await page.evaluate(() => {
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
    const endpointsByEdge = new Map<string, Set<string>>()
    document.querySelectorAll<HTMLElement>('.edge-label--full').forEach((label) => {
      const edgeId = label.dataset.edgeId
      if (!edgeId) return
      const endpoints = endpointsByEdge.get(edgeId) ?? new Set<string>()
      if (label.dataset.source) endpoints.add(label.dataset.source)
      if (label.dataset.target) endpoints.add(label.dataset.target)
      endpointsByEdge.set(edgeId, endpoints)
    })

    return [...document.querySelectorAll<SVGGElement>('.react-flow__edge')].flatMap((edge) => {
      const edgeId = edge.dataset.id ?? ''
      const endpoints = endpointsByEdge.get(edgeId) ?? new Set<string>()
      const path = edge.querySelector<SVGPathElement>('.react-flow__edge-path')
      const matrix = path?.getScreenCTM()
      if (!path || !matrix) return [{ edgeId, nodeId: 'missing-path' }]
      const length = path.getTotalLength()
      const hits = new Map<string, { x: number; y: number }>()
      for (let index = 1; index < 80; index += 1) {
        const point = path.getPointAtLength(length * index / 80)
        const screenPoint = new DOMPoint(point.x, point.y).matrixTransform(matrix)
        nodeRectangles.forEach((rectangle, nodeId) => {
          if (
            !endpoints.has(nodeId)
            && screenPoint.x > rectangle.left
            && screenPoint.x < rectangle.right
            && screenPoint.y > rectangle.top
            && screenPoint.y < rectangle.bottom
          ) hits.set(nodeId, { x: screenPoint.x, y: screenPoint.y })
        })
      }
      return [...hits].map(([nodeId, point]) => ({
        edgeId,
        nodeId,
        point,
        rectangle: nodeRectangles.get(nodeId),
        path: path.getAttribute('d'),
      }))
    })
  })

  expect(crossings).toEqual([])
})

test('keeps the graph visible when expanding archive-service adds no new neighbors', async ({ page }) => {
  const catalogId = await importDemoCatalog(page, 'No-op expansion regression')
  await page.goto(
    `/catalogs/${catalogId}/map?root=graph-entry-service&depth=1`
    + '&direction=BOTH&protocols=REST%2CKAFKA%2CRABBITMQ%2CMESSAGING&layout=RADIAL',
  )
  await expect.poll(() => renderedGraph(page)).toEqual({
    nodeCount: 5,
    visibleNodeCount: 5,
    edgeCount: 4,
  })

  await page.locator('.react-flow__node[data-id="audit-service"]').click()
  await page.getByRole('button', { name: 'Раскрыть соседей', exact: true }).click()
  await expect.poll(() => new URL(page.url()).searchParams.get('expanded')).toBe('audit-service')
  await expect.poll(() => renderedGraph(page)).toEqual({
    nodeCount: 6,
    visibleNodeCount: 6,
    edgeCount: 5,
  })

  await page.locator('.react-flow__node[data-id="archive-service"]').click()
  await startGraphRenderingMonitor(page)
  await page.getByRole('button', { name: 'Раскрыть соседей', exact: true }).click()
  await expect(page.getByText('Все соседи уже показаны', { exact: true })).toBeVisible()
  await expect.poll(() => renderedGraph(page)).toEqual({
    nodeCount: 6,
    visibleNodeCount: 6,
    edgeCount: 5,
  })
  await page.waitForTimeout(300)
  const transitionSamples = await stopGraphRenderingMonitor(page)
  expect(transitionSamples.length).toBeGreaterThan(0)
  expect(transitionSamples.every((sample) => (
    sample.nodeCount === 6
    && sample.visibleNodeCount === 6
    && sample.edgeCount === 5
  ))).toBe(true)
})

async function importDemoCatalog(
  page: import('@playwright/test').Page,
  name: string,
) {
  await page.goto('/catalogs/new')
  await page.locator('input[type=file]').setInputFiles(archivePath)
  await page.getByLabel('Название каталога необязательно').fill(name)
  await page.getByRole('button', { name: 'Построить карту' }).click()
  await page.waitForURL(/\/catalogs\/catalog-.*\/map/)
  const catalogId = page.url().match(/\/catalogs\/([^/]+)\//)?.[1]
  expect(catalogId).toBeTruthy()
  return catalogId
}

async function renderedGraph(page: import('@playwright/test').Page) {
  return page.evaluate(() => {
    const nodes = [...document.querySelectorAll<HTMLElement>('.react-flow__node')]
    return {
      nodeCount: nodes.length,
      visibleNodeCount: nodes.filter((node) => {
        const style = getComputedStyle(node)
        const rectangle = node.getBoundingClientRect()
        return style.visibility !== 'hidden'
          && Number(style.opacity) > 0
          && rectangle.width > 0
          && rectangle.height > 0
      }).length,
      edgeCount: document.querySelectorAll('.react-flow__edge').length,
    }
  })
}

async function startGraphRenderingMonitor(page: import('@playwright/test').Page) {
  await page.evaluate(() => {
    const monitoredWindow = window as typeof window & {
      graphRenderingSamples?: Array<{
        nodeCount: number
        visibleNodeCount: number
        edgeCount: number
      }>
      graphRenderingTimer?: number
    }
    monitoredWindow.graphRenderingSamples = []
    monitoredWindow.graphRenderingTimer = window.setInterval(() => {
      const nodes = [...document.querySelectorAll<HTMLElement>('.react-flow__node')]
      monitoredWindow.graphRenderingSamples?.push({
        nodeCount: nodes.length,
        visibleNodeCount: nodes.filter((node) => (
          getComputedStyle(node).visibility !== 'hidden'
        )).length,
        edgeCount: document.querySelectorAll('.react-flow__edge').length,
      })
    }, 20)
  })
}

async function stopGraphRenderingMonitor(page: import('@playwright/test').Page) {
  return page.evaluate(() => {
    const monitoredWindow = window as typeof window & {
      graphRenderingSamples?: Array<{
        nodeCount: number
        visibleNodeCount: number
        edgeCount: number
      }>
      graphRenderingTimer?: number
    }
    if (monitoredWindow.graphRenderingTimer !== undefined) {
      window.clearInterval(monitoredWindow.graphRenderingTimer)
    }
    return monitoredWindow.graphRenderingSamples ?? []
  })
}
