export interface ServiceNodeDimensionsInput {
  label: string
  root: boolean
  external: boolean
  warnings: number
}

export interface ServiceNodeDimensions {
  width: number
  height: number
}

const ICON_WIDTH = 36
const HORIZONTAL_PADDING = 24
const CONTENT_GAP = 11
const WARNING_WIDTH = 38
const CHARACTER_WIDTH = 6.5
const NAME_LINE_HEIGHT = 16
const META_LINE_HEIGHT = 14

export function serviceNodeDimensions({
  label,
  root,
  external,
  warnings,
}: ServiceNodeDimensionsInput): ServiceNodeDimensions {
  const width = root ? 260 : external ? 240 : 220
  const minimumHeight = root ? 90 : 72
  const reservedWidth = HORIZONTAL_PADDING + ICON_WIDTH + CONTENT_GAP +
    (warnings > 0 ? WARNING_WIDTH + CONTENT_GAP : 0)
  const charactersPerLine = Math.max(8, Math.floor((width - reservedWidth) / CHARACTER_WIDTH))
  const nameLines = Math.max(1, Math.ceil(label.length / charactersPerLine))
  const metadataLines = external ? 2 : 1
  const contentHeight = HORIZONTAL_PADDING +
    nameLines * NAME_LINE_HEIGHT +
    4 +
    metadataLines * META_LINE_HEIGHT

  return {
    width,
    height: Math.max(minimumHeight, contentHeight),
  }
}
