import { describe, expect, it } from 'vitest'
import { symmetricGraphBounds } from './mapViewport'

describe('symmetricGraphBounds', () => {
  it('keeps the root in the center while including an asymmetric graph', () => {
    const bounds = symmetricGraphBounds([
      { id: 'root', x: 100, y: 100, width: 200, height: 80 },
      { id: 'left', x: -300, y: 90, width: 180, height: 70 },
      { id: 'bottom', x: 140, y: 500, width: 180, height: 70 },
    ], 'root')

    expect(bounds).toEqual({ x: -300, y: -290, width: 1000, height: 860 })
    expect(bounds && bounds.x + bounds.width / 2).toBe(200)
    expect(bounds && bounds.y + bounds.height / 2).toBe(140)
  })

  it('returns null without nodes or a matching root', () => {
    expect(symmetricGraphBounds([], 'root')).toBeNull()
    expect(symmetricGraphBounds([
      { id: 'service', x: 0, y: 0, width: 220, height: 72 },
    ], 'root')).toBeNull()
  })
})
