import { resolve } from 'node:path'
import { expect, test } from '@playwright/test'

const archivePath = resolve(
  process.cwd(),
  '../fixtures/stress-20-bidirectional.zip',
)

test('renders twenty reciprocal first-depth services as twenty grouped edges', async ({ page }) => {
  await page.goto('/catalogs/new')
  await page.locator('input[type=file]').setInputFiles(archivePath)
  await page.getByLabel('Название каталога необязательно').fill('Stress 20 bidirectional')
  await page.getByRole('button', { name: 'Построить карту' }).click()
  await page.waitForURL(/\/catalogs\/catalog-.*\/map/)
  await page.locator('.service-node').first().waitFor()
  await page.locator('.map-state').waitFor({ state: 'detached' }).catch(() => undefined)

  await expect(page.locator('.service-node')).toHaveCount(21)
  await expect(page.locator('.react-flow__edge')).toHaveCount(20)
  await expect(page.locator('.edge-label--full')).toHaveCount(40)
  await expect(page.locator('.edge-label--compact')).toHaveCount(20)
  await expect(page.locator('.edge-label-connector')).toHaveCount(40)
  await expect(page.locator('.layout-warning--error')).toHaveCount(0)

  const initialVisibility = await labelVisibility(page)
  expect(initialVisibility).toEqual({ compact: 20, full: 0 })

  const visualGroups = await page.locator('.edge-label--full').evaluateAll((labels) => {
    const byEdge = new Map<string, Array<{ source?: string; target?: string }>>()
    labels.forEach((label) => {
      const element = label as HTMLElement
      const edgeId = element.dataset.edgeId ?? ''
      byEdge.set(edgeId, [
        ...(byEdge.get(edgeId) ?? []),
        {
          source: element.dataset.source,
          target: element.dataset.target,
        },
      ])
    })
    return [...byEdge.entries()].map(([edgeId, directions]) => ({
      edgeId,
      directions,
    }))
  })

  expect(visualGroups).toHaveLength(20)
  expect(visualGroups.every((group) => group.directions.length === 2)).toBe(true)
  expect(visualGroups.every((group) => {
    const rootOutgoing = group.directions.some((direction) => (
      direction.source === 'application-service' &&
      direction.target?.startsWith('bidirectional-service-')
    ))
    const rootIncoming = group.directions.some((direction) => (
      direction.target === 'application-service' &&
      direction.source?.startsWith('bidirectional-service-')
    ))
    return rootOutgoing && rootIncoming
  })).toBe(true)

  const markerPairs = await page.locator('.react-flow__edge-path').evaluateAll((paths) => (
    paths.map((path) => ({
      start: path.getAttribute('marker-start'),
      end: path.getAttribute('marker-end'),
    }))
  ))
  expect(markerPairs.every((markers) => markers.start && markers.end)).toBe(true)

  const compactOverlaps = await visibleLabelOverlaps(page, '.edge-label--compact')
  expect(compactOverlaps).toEqual([])

  const targetEdgeId = await page.locator('.react-flow__edge').evaluateAll((edges) => {
    const canvas = document.querySelector('.map-canvas')?.getBoundingClientRect()
    return edges.map((edge) => {
      const path = edge.querySelector<SVGPathElement>('.react-flow__edge-path')
      const box = path?.getBoundingClientRect()
      return {
        id: (edge as SVGGElement).dataset.id,
        visible: Boolean(canvas && box &&
          box.width > 10 &&
          box.height > 10 &&
          box.right > canvas.left &&
          box.left < canvas.right &&
          box.bottom > canvas.top &&
          box.top < canvas.bottom),
      }
    }).find((edge) => edge.visible)?.id
  })
  expect(targetEdgeId).toBeTruthy()
  const targetEdge = page.locator(
    `.react-flow__edge[data-id="${targetEdgeId}"] .react-flow__edge-interaction`,
  )
  await targetEdge.hover({ force: true })
  await expect.poll(() => labelVisibility(page)).toEqual({ compact: 0, full: 2 })
  expect(await visibleLabelOverlaps(page, '.edge-label--full')).toEqual([])
  const expandedSizes = await page.locator('.edge-label--full').evaluateAll((labels) => (
    labels
      .filter((label) => {
        const style = getComputedStyle(label)
        return style.visibility !== 'hidden' && Number(style.opacity) > 0.5
      })
      .map((label) => {
        const box = label.getBoundingClientRect()
        return { width: box.width, height: box.height }
      })
  ))
  expect(expandedSizes).toHaveLength(2)
  expect(Math.min(...expandedSizes.map((size) => size.height))).toBeGreaterThan(20)

  for (let index = 0; index < 8; index += 1) {
    await targetEdge.hover({ force: true })
    await page.locator('.react-flow__node[data-id="application-service"]').hover()
  }
  await expect(page.locator('.service-node')).toHaveCount(21)
  await expect(page.locator('.react-flow__edge')).toHaveCount(20)
  await expect(page.locator('.layout-warning--error')).toHaveCount(0)

  await targetEdge.dispatchEvent('click')
  await expect(page.getByText('Группа связей · 2')).toBeVisible()
  await expect(page.locator('.relation-direction-group')).toHaveCount(2)
  await expect.poll(() => labelVisibility(page)).toEqual({ compact: 0, full: 2 })

  await page.getByRole('button', { name: 'Закрыть детали' }).click()
  await expect.poll(() => labelVisibility(page)).toEqual({ compact: 20, full: 0 })

  const rest = page.getByRole('button', { name: 'REST', exact: true })
  const kafka = page.getByRole('button', { name: 'Kafka', exact: true })
  const rabbit = page.getByRole('button', { name: 'RabbitMQ', exact: true })

  await rest.click()
  await rabbit.click()
  await expect(page.locator('.service-node')).toHaveCount(21)
  await expect(page.locator('.react-flow__edge')).toHaveCount(20)
  await expect(page.locator('.edge-label--full')).toHaveCount(20)
  await expect(page.locator('.edge-label--compact')).toHaveCount(20)

  await kafka.click()
  await expect(page.locator('.service-node')).toHaveCount(1)
  await expect(page.locator('.react-flow__edge')).toHaveCount(0)
  await expect(page.locator('.react-flow')).toBeVisible()

  await rabbit.click()
  await expect(page.locator('.service-node')).toHaveCount(21)
  await expect(page.locator('.react-flow__edge')).toHaveCount(20)

  await kafka.click()
  await expect(page.locator('.service-node')).toHaveCount(21)
  await expect(page.locator('.react-flow__edge')).toHaveCount(20)
  await expect(page.locator('.edge-label--full')).toHaveCount(40)
  await expect(page.locator('.edge-label--compact')).toHaveCount(20)
})

async function labelVisibility(page: import('@playwright/test').Page) {
  return page.locator('.edge-label').evaluateAll((labels) => {
    const visible = labels.filter((label) => {
      const style = getComputedStyle(label)
      return style.visibility !== 'hidden' && Number(style.opacity) > 0.5
    })
    return {
      compact: visible.filter((label) => label.classList.contains('edge-label--compact')).length,
      full: visible.filter((label) => label.classList.contains('edge-label--full')).length,
    }
  })
}

async function visibleLabelOverlaps(
  page: import('@playwright/test').Page,
  selector: string,
) {
  return page.locator(selector).evaluateAll((labels) => {
    const boxes = labels
      .filter((label) => {
        const style = getComputedStyle(label)
        return style.visibility !== 'hidden' && Number(style.opacity) > 0.5
      })
      .map((label) => {
        const box = label.getBoundingClientRect()
        return {
          edgeId: (label as HTMLElement).dataset.edgeId,
          left: box.left,
          right: box.right,
          top: box.top,
          bottom: box.bottom,
        }
      })
    const overlaps: Array<{ left?: string; right?: string }> = []
    for (let leftIndex = 0; leftIndex < boxes.length; leftIndex += 1) {
      for (let rightIndex = leftIndex + 1; rightIndex < boxes.length; rightIndex += 1) {
        const left = boxes[leftIndex]
        const right = boxes[rightIndex]
        const overlapWidth = Math.min(left.right, right.right) - Math.max(left.left, right.left)
        const overlapHeight = Math.min(left.bottom, right.bottom) - Math.max(left.top, right.top)
        if (overlapWidth > 2 && overlapHeight > 2) {
          overlaps.push({ left: left.edgeId, right: right.edgeId })
        }
      }
    }
    return overlaps
  })
}
