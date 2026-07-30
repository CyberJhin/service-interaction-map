import { describe, expect, it } from 'vitest'
import { serviceNodeDimensions } from './nodeDimensions'

describe('serviceNodeDimensions', () => {
  it('keeps compact names at the default card height', () => {
    expect(serviceNodeDimensions({
      label: 'payment-service',
      root: false,
      external: false,
      warnings: 0,
    })).toEqual({ width: 220, height: 72 })
  })

  it('allocates additional height for a long service name', () => {
    const compact = serviceNodeDimensions({
      label: 'service',
      root: false,
      external: false,
      warnings: 1,
    })
    const long = serviceNodeDimensions({
      label: 'payments-and-settlements-orchestration-service-with-a-very-long-name',
      root: false,
      external: false,
      warnings: 1,
    })

    expect(long.width).toBe(compact.width)
    expect(long.height).toBeGreaterThan(compact.height)
  })
})
