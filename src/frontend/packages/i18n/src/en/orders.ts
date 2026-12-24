/**
 * The English strings of the Orders area. The source of the namespace's shape, which
 * `he/orders.ts` must match.
 *
 * The flag labels say each reason in words, never by colour alone (NFR-46), in DL §17's terms: an
 * address flag is a doubt about a customer's location.
 *
 * `placeLocation` is the screen where a dispatcher drags a flagged customer's location into place
 * (#220): *location*, never "pin", which in Planning fixes an order to a vehicle. In `heading`,
 * `<name>` marks the customer's name, which the screen isolates in its own `<bdi>` (NFR-136).
 *
 * `customerForm` is the form that registers a customer (#203). A customer's default window and
 * service time stand in for an order's own when the order gives none (FR-125). With no window, the
 * customer takes the company's window. The company has no default service time until FR-184, so a
 * customer saved without one has none, and an order that gives none is refused (BR-124).
 */
export const orders = {
  customerForm: {
    title: 'New customer',
    intro:
      "Enter the customer's details. The address is placed on the map after saving; a doubtful one appears in Flagged addresses.",
    name: 'Customer name',
    phone: 'Phone',
    address: 'Address',
    note: 'Notes for drivers',
    noteHint: 'Drivers see these at every stop for this customer.',
    window: 'Default delivery window',
    windowHint: "Leave both times empty to use the company's default window.",
    serviceTime: 'Default service time',
    serviceTimeHint: "Only with a window. If it's empty, each order needs its own service time.",
    save: 'Save customer',
    saved: 'The customer is saved.',
  },
  flagged: {
    title: 'Flagged addresses',
    caption: 'Customers whose address is flagged',
    loading: 'Loading the flagged addresses…',
    columns: {
      name: 'Customer',
      address: 'Address as typed',
      flags: 'Address flags',
      place: 'Location',
    },
    placeLink: 'Place location',
    filter: {
      label: 'Show customers flagged',
      withoutImport: 'For any reason but an import',
      any: 'For any reason',
    },
    showEvery: 'Show every flagged customer',
    empty: 'No customer has a flagged address.',
    noneMatch: 'No flagged customer matches this filter.',
  },
  placeLocation: {
    title: 'Addresses to check',
    count: '{{shown}} of {{total}} flagged customers shown. A flag never blocks the solve.',
    cards: 'Flagged customers',
    check: 'Check',
    heading: 'Place the location of <name>{{name}}</name>',
    instructions:
      'Drag the location to the delivery entrance, then save. A location placed by hand is kept over every later geocoding answer.',
    missing:
      'This address has no location yet, so the marker starts at the city centre. Drag it to the delivery entrance.',
    marker: 'Location of {{name}}',
    oldMarker: 'Location before the move',
    save: 'Save location',
    cancel: 'Cancel',
    saved: 'The location is saved.',
    changed:
      'This customer changed while you were placing it. Your point is still on the map: check it, then save again.',
    notListed:
      'This customer is not on the list of flagged addresses: there is no doubt about its address, or the customer is retired.',
    backToList: 'Back to the flagged addresses',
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
