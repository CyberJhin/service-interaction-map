import { expect, test } from '@playwright/test'
import { longServiceName, uploadCatalog } from './catalog-fixture'

test('lists the imported catalog on the workspace home', async ({ page }) => {
  await uploadCatalog(page)
  const catalogId = new URL(page.url()).pathname.split('/')[2]

  await page.goto('/')
  await expect(page.getByRole('heading', { name: 'Каталоги сервисов' })).toBeVisible()
  await expect(page.locator(`a[href="/catalogs/${catalogId}/map"]`)).toBeVisible()
  await expect(page.getByRole('link', { name: 'Создать каталог' })).toHaveAttribute('href', '/catalogs/new')
})

test('upload, filter, inspect relation and open export', async ({ page }) => {
  await uploadCatalog(page)
  await expectHealthyLayout(page)

  await expect(page.locator('.service-node')).toHaveCount(6)
  await expect(page.getByRole('button', { name: 'Kafka' })).toHaveAttribute('aria-pressed', 'true')
  await expectStableHover(page)

  await page.getByRole('button', { name: 'Слои' }).click()
  await expect(page).toHaveURL(/layout=LAYERED/)
  await expect(page.getByText('Рассчитываем расположение…')).toBeHidden()
  await expectHealthyLayout(page)

  await page.getByRole('button', { name: '1', exact: true }).click()
  await expect(page).toHaveURL(/depth=1/)

  await page.locator('.react-flow__edge').first().dispatchEvent('click')
  await expect(page.getByLabel('Детали выбранного элемента')).toBeVisible()
  await expect(page.getByText('Confidence')).toBeVisible()

  await page.getByRole('button', { name: 'Экспорт' }).click()
  await expect(page.getByRole('dialog', { name: 'Экспорт' })).toBeVisible()
  await expect(page.getByRole('link', { name: /JSON/ })).toHaveAttribute('download', '')
})

test('starts at depth one and progressively expands direct relations of selected services', async ({ page }) => {
  await uploadCatalog(page)

  await expect(page).toHaveURL(/depth=1/)
  await expect(page.locator('.service-node')).toHaveCount(6)
  await expect(page.getByText('archive-service')).toHaveCount(0)

  await page.locator('.react-flow__node[data-id="document-service"]').click()
  await page.getByRole('button', { name: 'Раскрыть соседей', exact: true }).click()

  await expect(page).toHaveURL(/expanded=document-service/)
  await expect(page.getByText('archive-service')).toBeVisible()
  await expect(page.locator('.service-node')).toHaveCount(7)
  await expect(page.locator('.react-flow__node[data-id="document-service"]')).toContainText('Ветка раскрыта')
  await expect(page.getByRole('status')).toContainText('Ветка document-service раскрыта')
  await expect(page.getByRole('status')).toContainText('1 новый сервис')

  await page.getByText('Веток: 1').click()
  await page.getByRole('button', { name: 'Свернуть ветку document-service' }).click()

  await expect(page).not.toHaveURL(/expanded=/)
  await expect(page.getByText('archive-service')).toHaveCount(0)
  await expect(page.locator('.service-node')).toHaveCount(6)

  await page.locator('.react-flow__node[data-id="customer-service"]').click()
  await page.getByRole('button', { name: 'Раскрыть соседей', exact: true }).click()
  await expect(page.getByRole('status')).toContainText('Все соседи уже показаны')
  await expect(page.getByRole('status')).toContainText(
    'Прямые связи customer-service уже находятся на карте.',
  )
})

test('keeps the graph mounted while unclassified relations are toggled next to RabbitMQ', async ({ page }) => {
  await uploadCatalog(page)
  const rest = page.getByRole('button', { name: 'REST', exact: true })
  const kafka = page.getByRole('button', { name: 'Kafka', exact: true })
  const messaging = page.getByRole('button', { name: 'Очередь', exact: true })
  const unknown = page.getByRole('button', { name: 'Не определено', exact: true })
  await rest.click()
  await expect(rest).toHaveAttribute('aria-pressed', 'false')
  await kafka.click()
  await expect(kafka).toHaveAttribute('aria-pressed', 'false')
  await messaging.click()
  await expect(messaging).toHaveAttribute('aria-pressed', 'false')
  await unknown.click()
  await expect(unknown).toHaveAttribute('aria-pressed', 'true')
  await expect(page.locator('.service-node')).toHaveCount(2)

  for (let index = 0; index < 4; index += 1) {
    await unknown.click()
    await expect(unknown).toHaveAttribute('aria-pressed', 'false')
    await expect(page.locator('.service-node')).toHaveCount(2)
    await unknown.click()
    await expect(unknown).toHaveAttribute('aria-pressed', 'true')
    await expect(page.locator('.service-node')).toHaveCount(2)
  }

  await expect(page).toHaveURL(/protocols=RABBITMQ%2CUNKNOWN/)
  await page.waitForTimeout(1_000)
  await expect(page.locator('.service-node')).toHaveCount(2)
  await expectHealthyLayout(page, false)
})

test('fits every radial node inside a 1280x720 canvas while keeping the root centered', async ({ page }) => {
  await page.setViewportSize({ width: 1280, height: 720 })
  await uploadCatalog(page)
  await page.getByRole('button', { name: 'Вписать карту' }).click()

  await expect.poll(() => page.locator('.map-canvas').evaluate((canvas) => {
    const canvasBox = canvas.getBoundingClientRect()
    const nodes = [...document.querySelectorAll<HTMLElement>('.service-node')]
    const root = document.querySelector<HTMLElement>('.react-flow__node[data-id="application-service"]')
    const rootBox = root?.getBoundingClientRect()
    return {
      allInside: nodes.every((node) => {
        const box = node.getBoundingClientRect()
        return box.left >= canvasBox.left - 1 &&
          box.right <= canvasBox.right + 1 &&
          box.top >= canvasBox.top - 1 &&
          box.bottom <= canvasBox.bottom + 1
      }),
      rootCentered: Boolean(rootBox) && Math.abs(
        (rootBox!.left + rootBox!.right) / 2 - (canvasBox.left + canvasBox.right) / 2,
      ) <= 2 && Math.abs(
        (rootBox!.top + rootBox!.bottom) / 2 - (canvasBox.top + canvasBox.bottom) / 2,
      ) <= 2,
    }
  })).toEqual({ allInside: true, rootCentered: true })
})

test('combines reciprocal service relations into one directional corridor', async ({ page }) => {
  await uploadCatalog(page)
  const reciprocalLabels = page.locator(
    '.edge-label[data-source="application-service"][data-target="document-service"], ' +
    '.edge-label[data-source="document-service"][data-target="application-service"]',
  )
  await expect(reciprocalLabels).toHaveCount(2)

  const grouped = await reciprocalLabels.evaluateAll((labels) => labels.map((label) => {
    const element = label as HTMLElement
    const edgeId = element.dataset.edgeId
    const path = document.querySelector<SVGPathElement>(
      `.react-flow__edge[data-id="${edgeId}"] .react-flow__edge-path`,
    )
    const matrix = path?.getScreenCTM()
    if (!path || !matrix) {
      return {
        missing: true,
        edgeId,
        side: null,
        labelCenter: null,
        markerStart: null,
        markerEnd: null,
      }
    }
    const box = element.getBoundingClientRect()
    return {
      missing: false,
      edgeId,
      side: element.dataset.labelSide,
      labelCenter: { x: box.x + box.width / 2, y: box.y + box.height / 2 },
      markerStart: path.getAttribute('marker-start'),
      markerEnd: path.getAttribute('marker-end'),
    }
  }))

  expect(grouped.every((item) => !item.missing)).toBe(true)
  expect(new Set(grouped.map((item) => item.edgeId)).size).toBe(1)
  expect(new Set(grouped.map((item) => item.side))).toEqual(new Set(['forward', 'reverse']))
  expect(grouped[0].markerStart).toBeTruthy()
  expect(grouped[0].markerEnd).toBeTruthy()
  expect(Math.hypot(
    (grouped[0].labelCenter?.x ?? 0) - (grouped[1].labelCenter?.x ?? 0),
    (grouped[0].labelCenter?.y ?? 0) - (grouped[1].labelCenter?.y ?? 0),
  )).toBeGreaterThan(40)

  const groupedEdgeId = grouped[0].edgeId
  expect(groupedEdgeId).toBeTruthy()
  await page.locator(`.react-flow__edge[data-id="${groupedEdgeId}"]`).dispatchEvent('click')
  await expect(page.getByText('Группа связей · 2')).toBeVisible()
  await expect(page.locator('.relation-direction-group')).toHaveCount(2)
  await expect(page.locator('.relation-direction-group > h3', {
    hasText: 'application-service → document-service',
  })).toBeVisible()
  await expect(page.locator('.relation-direction-group > h3', {
    hasText: 'document-service → application-service',
  })).toBeVisible()
})

test('opens a service catalog card and shows the untouched YAML source', async ({ page }) => {
  await uploadCatalog(page)
  await page.getByRole('link', { name: 'Сервисы' }).click()
  await expect(page.getByRole('heading', { name: 'Сервисы каталога' })).toBeVisible()

  const serviceCard = page.getByRole('button', { name: 'Открыть сервис application-service' })
  const cardReadability = await serviceCard.evaluate((element) => {
    const title = element.querySelector('strong')
    const meta = element.querySelector('.service-list-card__content > span')
    return {
      height: element.getBoundingClientRect().height,
      titleSize: Number.parseFloat(title ? getComputedStyle(title).fontSize : '0'),
      metaSize: Number.parseFloat(meta ? getComputedStyle(meta).fontSize : '0'),
    }
  })
  expect(cardReadability.height).toBeGreaterThanOrEqual(82)
  expect(cardReadability.titleSize).toBeGreaterThanOrEqual(15)
  expect(cardReadability.metaSize).toBeGreaterThanOrEqual(12)

  await serviceCard.click()
  const drawer = page.getByRole('dialog', { name: 'application-service' })
  await expect(drawer).toBeVisible()
  await expect(drawer.getByText('application.events')).toBeVisible()

  await drawer.getByRole('tab', { name: /config\.yaml/ }).click()
  const source = drawer.getByLabel('Исходный YAML application-service/config.yaml')
  await expect(source).toBeVisible()
  await expect(source.locator('.yaml-token--placeholder').filter({ hasText: '${DOCUMENT_URL}' })).toBeVisible()
  expect(await source.locator('.yaml-code__number').count()).toBeGreaterThan(20)
  await expect(source).toContainText('create-document: ${integration.document-service.base-url}/documents')

  const bounds = await drawer.evaluate((element) => {
    const box = element.getBoundingClientRect()
    return {
      insideViewport: box.left >= 0 && box.right <= window.innerWidth && box.bottom <= window.innerHeight,
      noHorizontalOverflow: element.scrollWidth <= element.clientWidth + 1,
    }
  })
  expect(bounds).toEqual({ insideViewport: true, noHorizontalOverflow: true })
})

for (const viewport of [
  { width: 1280, height: 800 },
  { width: 1440, height: 900 },
  { width: 1920, height: 1080 },
]) {
  test(`visual radial map ${viewport.width}x${viewport.height}`, async ({ page }) => {
    await page.setViewportSize(viewport)
    await uploadCatalog(page)
    await expectHealthyLayout(page)
    await page.mouse.move(0, 0)
    await expect(page.getByRole('tooltip')).toHaveCount(0)
    await expect.poll(() => page.locator('.service-node').evaluateAll((nodes) => (
      nodes.every((node) => getComputedStyle(node).opacity === '1')
    ))).toBe(true)
    await expect(page).toHaveScreenshot(`edge-labels-final-${viewport.width}x${viewport.height}.png`, {
      fullPage: true,
    })
  })
}

async function expectHealthyLayout(
  page: import('@playwright/test').Page,
  expectMessaging = true,
) {
  await expect(page.locator('.layout-warning--error')).toHaveCount(0)
  const nodeCount = await page.locator('.service-node').count()
  expect(nodeCount).toBeGreaterThan(0)
  await expect.poll(() => page.locator('.service-node').evaluateAll((nodes) => {
    const positions = nodes.map((node) => {
      const box = node.getBoundingClientRect()
      return `${Math.round(box.x)}:${Math.round(box.y)}`
    })
    return new Set(positions).size
  })).toBe(nodeCount)
  await expectAttachedEdgeLabels(page, expectMessaging)
  await expectVisibleEdgeCorridors(page)
  await expectVisibleArrowTargets(page)
  await expectContainedServiceNames(page, expectMessaging)
}

async function expectStableHover(page: import('@playwright/test').Page) {
  const customer = page.getByRole('article', { name: 'Сервис customer-service, уровень 1' })
  const payment = page.getByRole('article', { name: `Сервис ${longServiceName}, уровень 1` })
  const unrelated = page.locator('.react-flow__node').filter({ hasText: 'email-service' })

  for (let index = 0; index < 12; index += 1) {
    await (index % 2 === 0 ? customer : payment).hover()
  }

  await expect(page.locator('.service-node')).toHaveCount(6)
  await expect(unrelated).toHaveCSS('opacity', '0.28')
  const preview = page.getByRole('tooltip')
  await expect(preview).toContainText(longServiceName)
  const previewFontSize = await preview.locator('strong').evaluate(
    (element) => Number.parseFloat(getComputedStyle(element).fontSize),
  )
  expect(previewFontSize).toBeGreaterThanOrEqual(14)
  await expect(page.locator('.layout-warning--error')).toHaveCount(0)
}

async function expectContainedServiceNames(
  page: import('@playwright/test').Page,
  expectLongService: boolean,
) {
  const labels = await page.locator('.service-node__content strong').evaluateAll((elements) => (
    elements.map((element) => {
      const label = element as HTMLElement
      const card = label.closest<HTMLElement>('.service-node')
      const labelBox = label.getBoundingClientRect()
      const cardBox = card?.getBoundingClientRect()
      return {
        fullTextVisible: label.textContent === label.title,
        insideRight: cardBox ? labelBox.right <= cardBox.right + 1 : false,
        insideBottom: cardBox ? labelBox.bottom <= cardBox.bottom + 1 : false,
        cardHasNoHorizontalOverflow: card ? card.scrollWidth <= card.clientWidth + 1 : false,
      }
    })
  ))
  expect(labels.every((label) => Object.values(label).every(Boolean))).toBe(true)

  if (!expectLongService) return

  const longLabel = page.locator('.service-node__content strong', { hasText: longServiceName })
  await expect(longLabel).toHaveText(longServiceName)
  const wrapping = await longLabel.evaluate((element) => {
    const style = getComputedStyle(element)
    return {
      height: element.getBoundingClientRect().height,
      lineHeight: Number.parseFloat(style.lineHeight),
      whiteSpace: style.whiteSpace,
    }
  })
  expect(wrapping.whiteSpace).toBe('normal')
  expect(wrapping.height).toBeGreaterThan(wrapping.lineHeight)
}

async function expectAttachedEdgeLabels(
  page: import('@playwright/test').Page,
  expectMessaging: boolean,
) {
  const measurement = await page.locator('.edge-label').evaluateAll((labels) => {
    const viewport = document.querySelector<HTMLElement>('.react-flow__viewport')
    const zoom = viewport
      ? new DOMMatrixReadOnly(getComputedStyle(viewport).transform).a
      : 1
    const distances = labels.map((label) => {
      const edgeId = (label as HTMLElement).dataset.edgeId
      const path = document.querySelector<SVGPathElement>(
        `.react-flow__edge[data-id="${edgeId}"] .react-flow__edge-path`,
      )
      const matrix = path?.getScreenCTM()
      if (!path || !matrix) return Number.POSITIVE_INFINITY
      const labelBox = label.getBoundingClientRect()
      const labelCenter = {
        x: labelBox.x + labelBox.width / 2,
        y: labelBox.y + labelBox.height / 2,
      }
      const length = path.getTotalLength()
      let minimum = Number.POSITIVE_INFINITY
      for (let index = 0; index <= 100; index += 1) {
        const point = path.getPointAtLength(length * index / 100)
        const screenPoint = new DOMPoint(point.x, point.y).matrixTransform(matrix)
        minimum = Math.min(minimum, Math.hypot(
          labelCenter.x - screenPoint.x,
          labelCenter.y - screenPoint.y,
        ))
      }
      return minimum
    })
    return { distances, zoom }
  })
  expect(Math.max(...measurement.distances)).toBeLessThan(
    50 * Math.max(1, measurement.zoom),
  )

  const rabbitLabel = page.locator('.edge-label[data-protocols="RABBITMQ"]')
  await expect(rabbitLabel).toHaveCount(1)
  await expect(rabbitLabel).toHaveCSS('--edge-color', '#27984a')

  if (expectMessaging) {
    const messagingLabel = page.locator('.edge-label[data-protocols="MESSAGING"]')
    await expect(messagingLabel).toHaveCount(1)
    await expect(messagingLabel).toHaveCSS('--edge-color', '#7657c8')
  }
}

async function expectVisibleArrowTargets(page: import('@playwright/test').Page) {
  const arrowTargets = await page.locator('.edge-label').evaluateAll((labels) => {
    return labels.map((label) => {
      const edgeId = (label as HTMLElement).dataset.edgeId
      const targetId = (label as HTMLElement).dataset.target
      const target = document.querySelector<HTMLElement>(`.react-flow__node[data-id="${targetId}"]`)
      const path = document.querySelector<SVGPathElement>(
        `.react-flow__edge[data-id="${edgeId}"] .react-flow__edge-path`,
      )
      const matrix = path?.getScreenCTM()
      if (!target || !path || !matrix) {
        return {
          inside: true,
          distance: 0,
          missing: { edgeId, targetId, target: !target, path: !path, matrix: !matrix },
        }
      }
      const reverse = (label as HTMLElement).dataset.labelSide === 'reverse'
      const point = path.getPointAtLength(reverse ? 0 : path.getTotalLength())
      const screenPoint = new DOMPoint(point.x, point.y).matrixTransform(matrix)
      const box = target.getBoundingClientRect()
      const labelBox = label.getBoundingClientRect()
      const inside = screenPoint.x > box.left && screenPoint.x < box.right &&
        screenPoint.y > box.top && screenPoint.y < box.bottom
      const boundaryDistance = Math.min(
        Math.abs(screenPoint.x - box.left),
        Math.abs(screenPoint.x - box.right),
        Math.abs(screenPoint.y - box.top),
        Math.abs(screenPoint.y - box.bottom),
      )
      const coveredByLabel = screenPoint.x >= labelBox.left && screenPoint.x <= labelBox.right &&
        screenPoint.y >= labelBox.top && screenPoint.y <= labelBox.bottom
      const dx = screenPoint.x < box.left
        ? box.left - screenPoint.x
        : screenPoint.x > box.right ? screenPoint.x - box.right : 0
      const dy = screenPoint.y < box.top
        ? box.top - screenPoint.y
        : screenPoint.y > box.bottom ? screenPoint.y - box.bottom : 0
      return {
        inside,
        coveredByLabel,
        boundaryDistance,
        distance: Math.hypot(dx, dy),
        point: { x: screenPoint.x, y: screenPoint.y },
        box: { left: box.left, right: box.right, top: box.top, bottom: box.bottom },
      }
    })
  })
  expect(
    arrowTargets.every(({ coveredByLabel, boundaryDistance, distance }) => (
      !coveredByLabel && boundaryDistance <= 1.5 && distance <= 1.5
    )),
    JSON.stringify(arrowTargets),
  ).toBe(true)
}

async function expectVisibleEdgeCorridors(page: import('@playwright/test').Page) {
  const corridors = await page.locator('.edge-label').evaluateAll((labels) => {
    const outside = (point: DOMPoint, box: DOMRect) => (
      point.x < box.left || point.x > box.right || point.y < box.top || point.y > box.bottom
    )
    const rectangleDistance = (left: DOMRect, right: DOMRect) => {
      const horizontal = Math.max(left.left - right.right, right.left - left.right, 0)
      const vertical = Math.max(left.top - right.bottom, right.top - left.bottom, 0)
      return Math.hypot(horizontal, vertical)
    }

    return labels.map((label) => {
      const edgeId = (label as HTMLElement).dataset.edgeId
      const sourceId = (label as HTMLElement).dataset.source
      const targetId = (label as HTMLElement).dataset.target
      const source = document.querySelector<HTMLElement>(`.react-flow__node[data-id="${sourceId}"]`)
      const target = document.querySelector<HTMLElement>(`.react-flow__node[data-id="${targetId}"]`)
      const path = document.querySelector<SVGPathElement>(
        `.react-flow__edge[data-id="${edgeId}"] .react-flow__edge-path`,
      )
      const matrix = path?.getScreenCTM()
      if (!source || !target || !path || !matrix) {
        return { edgeId, nodeGap: 0, exposedLength: 0, missing: true }
      }

      const sourceBox = source.getBoundingClientRect()
      const targetBox = target.getBoundingClientRect()
      const length = path.getTotalLength()
      let exposedLength = 0
      let previous = new DOMPoint(
        path.getPointAtLength(0).x,
        path.getPointAtLength(0).y,
      ).matrixTransform(matrix)
      for (let index = 1; index <= 120; index += 1) {
        const point = path.getPointAtLength(length * index / 120)
        const current = new DOMPoint(point.x, point.y).matrixTransform(matrix)
        const midpoint = new DOMPoint(
          (previous.x + current.x) / 2,
          (previous.y + current.y) / 2,
        )
        if (outside(midpoint, sourceBox) && outside(midpoint, targetBox)) {
          exposedLength += Math.hypot(current.x - previous.x, current.y - previous.y)
        }
        previous = current
      }
      return {
        edgeId,
        nodeGap: rectangleDistance(sourceBox, targetBox),
        exposedLength,
        missing: false,
      }
    })
  })

  expect(
    corridors.every(({ missing, nodeGap, exposedLength }) => !missing && nodeGap >= 24 && exposedLength >= 28),
    JSON.stringify(corridors),
  ).toBe(true)
}
