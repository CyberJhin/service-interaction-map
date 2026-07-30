export function exportFilter(node: HTMLElement) {
  return ![
    'react-flow__controls',
    'react-flow__minimap',
    'details-panel',
    'map-state',
    'layout-warning',
  ].some((className) => node.classList?.contains(className))
}
