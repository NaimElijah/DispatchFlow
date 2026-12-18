/**
 * The English strings of the Orders area. The source of the namespace's shape, which
 * `he/orders.ts` must match.
 *
 * The flag labels say each reason in words, never by colour alone (NFR-46), in DL §17's terms: an
 * address flag is a doubt about a customer's location.
 */
export const orders = {
  flagged: {
    title: 'Flagged addresses',
    caption: 'Customers whose address is flagged',
    loading: 'Loading the flagged addresses…',
    columns: {
      name: 'Customer',
      address: 'Address as typed',
      flags: 'Address flags',
    },
    filter: {
      label: 'Show customers flagged',
      withoutImport: 'For any reason but an import',
      any: 'For any reason',
    },
    showEvery: 'Show every flagged customer',
    empty: 'No customer has a flagged address.',
    noneMatch: 'No flagged customer matches this filter.',
  },
  addressFlags: {
    NO_MATCH: 'No match',
    PARTIAL_MATCH: 'Placed only roughly: unsure of the house, or only the street or the town found',
    AMBIGUOUS_MATCH: 'Several candidates',
    OUTSIDE_SERVICE_AREA: 'Outside the service area',
    FAR_FROM_ROAD: 'Far from a road',
    CREATED_BY_IMPORT: 'Created by an import',
  },
} as const
