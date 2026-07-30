import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import { toPng } from 'html-to-image'
import { exportFilter } from '../lib/export'
import { ExportDialog } from './ExportDialog'

vi.mock('html-to-image', () => ({
  toPng: vi.fn().mockResolvedValue('data:image/png;base64,test'),
  toSvg: vi.fn().mockResolvedValue('data:image/svg+xml;base64,test'),
}))

describe('ExportDialog', () => {
  it('filters browser controls and keeps graph content', () => {
    const controls = document.createElement('div')
    controls.className = 'react-flow__controls'
    const node = document.createElement('article')
    node.className = 'service-node'

    expect(exportFilter(controls)).toBe(false)
    expect(exportFilter(node)).toBe(true)
  })

  it('exports PNG with selected scale and exposes normalized JSON', async () => {
    const user = userEvent.setup()
    const capture = document.createElement('div')
    document.body.append(capture)
    vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(() => undefined)

    render(
      <ExportDialog
        open
        onClose={vi.fn()}
        captureElement={capture}
        catalogId="catalog-test"
        catalogName="Test catalog"
        root="application-service"
        jsonUrl="/api/v1/catalogs/catalog-test/graph/export.json?root=application-service"
      />,
    )

    expect(screen.getByRole('link', { name: /JSON/ })).toHaveAttribute(
      'href',
      '/api/v1/catalogs/catalog-test/graph/export.json?root=application-service',
    )
    await user.click(screen.getByRole('button', { name: /PNG/ }))

    await waitFor(() => expect(toPng).toHaveBeenCalled())
    expect(vi.mocked(toPng).mock.calls[0]?.[1]).toMatchObject({
      backgroundColor: '#ffffff',
      pixelRatio: 2,
    })
  })
})
