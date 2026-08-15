import type { IntegrationChange } from '../types/api'

export function buildIntegrationFocusUrl(catalogId: string, revisionId: string, change: IntegrationChange) {
  const snapshot = change.after ?? change.before
  if (!snapshot) return `/catalogs/${catalogId}/map?revisionId=${encodeURIComponent(revisionId)}`
  return `/catalogs/${catalogId}/map?root=${encodeURIComponent(snapshot.sourceServiceId)}&depth=2&direction=BOTH&protocols=${change.protocol}&layout=LAYERED&revisionId=${encodeURIComponent(revisionId)}&focusRelation=${encodeURIComponent(snapshot.relationId)}`
}
