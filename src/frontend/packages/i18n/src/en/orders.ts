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
 *
 * `orderForm` is the form that places an order (#212): priority 1 is the most important, as the
 * ARD's Appendix A has it (BR-53). `customerPicker` finds the order's customer by name, phone or
 * address (FR-134). `{{count}}` in `cut` and `found` is how many customers the list shows.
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
  orderForm: {
    title: 'New order',
    intro:
      "Find the customer, choose the delivery date, then enter the weight and volume. If the window or the service time is left empty, the customer's default is used.",
    date: 'Delivery date',
    window: 'Delivery window',
    windowHint: "Leave both times empty to use the customer's default window.",
    weight: 'Weight',
    volume: 'Volume',
    serviceTime: 'Service time',
    serviceTimeHint: "Leave it empty to use the customer's default service time.",
    priority: 'Priority',
    priorityHint: '1 is the most important, 5 the least.',
    details: 'Delivery details',
    reference: 'Order reference',
    referenceHint: "Such as the shop's order number. No two orders of a date share one.",
    note: 'Note for the driver',
    recipient: 'Recipient',
    recipientName: "Recipient's name",
    recipientPhone: "Recipient's phone",
    recipientHint: 'Only when someone other than the customer receives the order.',
    floor: 'Floor',
    apartment: 'Apartment',
    entranceCode: 'Entrance code',
    save: 'Save order',
    saved: 'The order is saved. The customer and date stay for the next order.',
  },
  customerPicker: {
    label: 'Customer',
    hint: 'Type a name, phone or address, then choose the customer from the list.',
    searching: 'Searching…',
    none: 'No customer matches. Check the spelling, or add the customer first.',
    cut: 'Only the first {{count}} matches are shown. Type more to narrow the list.',
    found: 'Customers found: {{count}}',
    notChosen: 'No customer is chosen yet. Choose one from the list.',
    addCustomer: 'Add a new customer (opens in a new tab)',
    retired: 'Retired: gets no new orders',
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
