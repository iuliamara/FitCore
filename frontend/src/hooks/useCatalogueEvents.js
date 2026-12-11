import { useResourceEvents } from './useResourceEvents'

export function useCatalogueEvents(refresh) {
  useResourceEvents(refresh, 'catalogue-changed membership-changed')
}
