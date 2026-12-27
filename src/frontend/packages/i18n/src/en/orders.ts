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
 *
 * `importScreen` is the screen where an orders file is uploaded and checked (#224). A rejected row is
 * left out of the import, never imported, and the count of rows that should import is the preview's,
 * no promise: confirming checks every row again (FR-204, ADR-172), so `result` words the confirmation's
 * own answer (#231). `discard` deletes a preview's rows at once (FR-399). `importColumns` names each column
 * of the file by its key, which a refusal sends and the screen never shows alone (ADR-043). `importErrors`
 * words a row's errors, with what to fix in the file (NFR-144): `codes` by the row error's code, and
 * `refusals` by the `refusal` a `FIELD_REFUSED` carries, after its column's name. `_one`, `_two` and
 * `_other` are i18next's plural forms: Hebrew has one for two, so both files do.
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
  importScreen: {
    title: 'Import orders',
    steps: {
      label: 'Import steps',
      upload: 'Upload file',
      check: 'Check every row',
      confirm: 'Confirm',
      done: 'Done',
      current: 'Current step',
    },
    upload: {
      label: 'Orders file',
      hint: 'A CSV file saved as UTF-8, of at most 5 MB and 1,000 order rows.',
      placeholder: 'Choose a CSV file',
      send: 'Upload and check',
      sending: 'Uploading the file and checking every row…',
      another: 'Upload another file',
      stillShown: 'The rows shown are still those of the file uploaded before.',
      changed: {
        text: 'This file changed after it was chosen.',
        nextStep: 'Choose it again, then upload it.',
      },
    },
    tooLarge: {
      text: 'This file is larger than 5 MB, so it was not imported.',
      nextStep: 'Split it into smaller files, each with the header row, and upload each one.',
    },
    summary: {
      rejected_one: 'One row is rejected',
      rejected_two: 'Two rows are rejected',
      rejected_other: '{{count}} rows are rejected',
      leftOut: 'A rejected row is left out of the import.',
      shouldImport_one: 'One row should import. Confirming checks every row again.',
      shouldImport_two: 'Two rows should import. Confirming checks every row again.',
      shouldImport_other: '{{count}} rows should import. Confirming checks every row again.',
      noneToImport: 'No row can be imported. Fix the file, then upload it again.',
      clean: 'Every row passed the check',
      more_one: 'And one more rejected row, in the table below.',
      more_two: 'And two more rejected rows, in the table below.',
      more_other: 'And {{count}} more rejected rows, in the table below.',
      row: 'Row {{row}}',
    },
    file: {
      counts: "The file's figures",
      rows: 'Rows',
      shouldImport: 'Should import',
      rejected: 'Rejected',
      expires: 'This preview is kept until {{time}}. After that, upload the file again.',
      minutesLeft_one: 'One minute left to confirm it.',
      minutesLeft_two: 'Two minutes left to confirm it.',
      minutesLeft_other: '{{count}} minutes left to confirm it.',
      imported: 'Imported',
      leftOut: 'Left out',
      newCustomers: 'New customers',
    },
    confirm: {
      button: 'Confirm import',
      shouldImport_one: 'Confirming imports the one row that should import.',
      shouldImport_two: 'Confirming imports the two rows that should import.',
      shouldImport_other: 'Confirming imports the {{count}} rows that should import.',
      leavesOut_one: 'It leaves out the rejected row.',
      leavesOut_two: 'It leaves out the two rejected rows.',
      leavesOut_other: 'It leaves out the {{count}} rejected rows.',
      noneToImport:
        'Every row is rejected, so there is nothing to confirm. Fix the file, then upload it again.',
      nothingNow:
        'No row is valid now, so there is nothing to confirm. Upload the fixed file, or discard this preview.',
    },
    discard: {
      button: 'Discard',
      question: 'Discard this preview?',
      explanation: 'Its rows are deleted at once, and nothing is imported.',
      yes: 'Discard the preview',
      no: 'Keep it',
      done: 'The preview is discarded, and its rows are deleted.',
      doneNextStep: 'To start a new import, upload a file.',
    },
    result: {
      imported_one: 'One order is imported',
      imported_two: 'Two orders are imported',
      imported_other: '{{count}} orders are imported',
      newCustomers_one: 'One new customer is created.',
      newCustomers_two: 'Two new customers are created.',
      newCustomers_other: '{{count}} new customers are created.',
      newCustomersLocation:
        'A new customer has no location until geocoding finds one or a dispatcher places it, and until then its orders cannot be planned. Check them in Flagged addresses.',
      leftOut_one: 'One row is left out',
      leftOut_two: 'Two rows are left out',
      leftOut_other: '{{count}} rows are left out',
      leftOutNextStep:
        'Confirming checked every row again. Fix the rows left out, then upload a file of those rows only.',
    },
    nothingToImport: {
      heading: 'Nothing was imported',
      text: 'Customers, order references or dates may have changed since the check, so no row is valid now. The preview is kept: fix the rows and upload the file again, or discard the preview.',
    },
    ended: {
      stale: {
        text: 'This preview ended after this page read it: it was confirmed or discarded in another tab, or its hour passed.',
        nextStep:
          'If it was confirmed in another tab, its orders are in already. Otherwise, upload the file again.',
      },
      gone: {
        text: 'This preview no longer exists: it was discarded, or its hour passed.',
        nextStep: 'Upload the file again to check it anew.',
      },
    },
    table: {
      caption: "The file's rows",
      rejectedOnly: 'Show the rejected rows only',
      noneRejected: 'No row is rejected.',
      shown: 'Showing {{shown}} of {{total}} rows',
      columns: {
        row: 'Row',
        name: 'Customer',
        address: 'Address',
        date: 'Date',
        window: 'Window',
        weight: 'kg',
        volume: 'Litres',
        status: 'Status',
        reasons: 'Reasons',
      },
      rejected: 'Rejected',
      valid: 'Should import',
      imported: 'Imported',
      leftOut: 'Left out',
      atFault: 'This cell has an error',
    },
  },
  importColumns: {
    CUSTOMER_NAME: 'Customer name',
    ADDRESS: 'Address',
    PHONE: 'Phone',
    DATE: 'Date',
    WINDOW_START: 'Window start',
    WINDOW_END: 'Window end',
    WEIGHT_KG: 'Weight (kg)',
    VOLUME_L: 'Volume (litres)',
    SERVICE_MIN: 'Service time (minutes)',
    PRIORITY: 'Priority',
    LEAVE_AT_DOOR: 'Leave at the door',
    REFERENCE: 'Order reference',
    DELIVERY_NOTE: 'Note for the driver',
    FLOOR: 'Floor',
    APARTMENT: 'Apartment',
    ENTRANCE_CODE: 'Entrance code',
    RECIPIENT_NAME: "Recipient's name",
    RECIPIENT_PHONE: "Recipient's phone",
  },
  importErrors: {
    codes: {
      FIELD_MISSING: {
        text: '{{column}} is empty.',
        nextStep: 'Fill in the cell, then upload the file again.',
      },
      FIELD_UNREADABLE: {
        text: '{{column}} cannot be read as its kind of value.',
        nextStep: "Correct the cell's value, then upload the file again.",
      },
      FIELD_REFUSED: {
        text: '{{column}}: {{refusal}}',
        nextStep: '{{nextStep}}',
      },
      ROW_WIDTH_MISMATCH: {
        text: 'The row has {{cells}} cells, and the header {{expected}}.',
        nextStep: 'Look for a missing or an extra comma in the row, then upload the file again.',
      },
      NEW_CUSTOMER_NEEDS_NAME_AND_PHONE: {
        text: 'No customer has this address, and a new customer needs both a name and a phone.',
        nextStep:
          "Fill in the customer's name and phone, or correct the address, then upload the file again.",
      },
      NO_SERVICE_TIME: {
        text: 'The row has no service time, and neither its customer nor the company has a default one.',
        nextStep: 'Fill in the service time in minutes, then upload the file again.',
      },
      AMBIGUOUS_ADDRESS: {
        text: 'Several customers have this address:',
        nextStep:
          'Add this order in New order, where you choose the customer. The import leaves this row out.',
      },
      DATE_IN_PAST: {
        text: 'The date {{date}} has already passed.',
        nextStep: 'Change it to today or a later date, then upload the file again.',
      },
      DATE_TOO_FAR_AHEAD: {
        text: 'The date {{date}} is more than a year away.',
        nextStep: 'Check the year: the latest date is {{latest}}. Then upload the file again.',
      },
      DUPLICATE_ORDER_REFERENCE: {
        text: 'Another order on {{date}}, or an earlier row of this file, has this reference.',
        nextStep: 'Change the reference or leave it empty, then upload the file again.',
      },
      DATE_FULL: {
        text: 'The date {{date}} already holds the most orders a day can take, {{limit}}, counting the rows above this one.',
        nextStep: 'Move the row to another date, then upload the file again.',
      },
      NONEXISTENT_LOCAL_TIME: {
        text: 'The default window starts or ends at {{localTime}}, in the hour the clock skips that day.',
        nextStep:
          'Give the row its own window, outside the skipped hour, then upload the file again.',
      },
    },
    refusals: {
      BLANK_ADDRESS: {
        text: 'The address is blank.',
        nextStep: 'Fill in the address, then upload the file again.',
      },
      BLANK_CONTACT_NAME: {
        text: 'The name is blank.',
        nextStep: 'Fill in the name, then upload the file again.',
      },
      INVALID_PHONE_NUMBER: {
        text: 'This is not a valid phone number.',
        nextStep:
          'Write the full number with its area code, such as 050-001-2345, then upload the file again.',
      },
      TEXT_TOO_LONG: {
        text: 'The text is too long.',
        nextStep: 'Shorten it, then upload the file again.',
      },
      TEXT_HAS_FORBIDDEN_CHARACTERS: {
        text: 'The text has characters that cannot be stored.',
        nextStep: 'Remove any unusual characters, then upload the file again.',
      },
      DATE_OUT_OF_RANGE: {
        text: 'The date is too far in the past or the future.',
        nextStep: 'Correct the date, then upload the file again.',
      },
      INVALID_TIME_WINDOW: {
        text: 'The window must end after it starts.',
        nextStep: 'Correct the start or the end, then upload the file again.',
      },
      NONEXISTENT_LOCAL_TIME: {
        text: 'This time does not exist on that day: the clock skips that hour.',
        nextStep: 'Choose a time outside the skipped hour, then upload the file again.',
      },
      NON_POSITIVE_QUANTITY: {
        text: 'The amount must be more than zero.',
        nextStep: 'Write an amount greater than zero, then upload the file again.',
      },
      QUANTITY_OUT_OF_RANGE: {
        text: 'The amount is too large, or has more than two decimals.',
        nextStep: 'Write a smaller amount, with at most two decimals, then upload the file again.',
      },
      PRIORITY_OUT_OF_RANGE: {
        text: 'The priority is not from 1 to 5.',
        nextStep: 'Write a priority from 1, the most important, to 5, then upload the file again.',
      },
      NON_POSITIVE_SERVICE_TIME: {
        text: 'The service time must be more than zero.',
        nextStep: 'Write a service time of at least one minute, then upload the file again.',
      },
      SERVICE_TIME_TOO_LONG: {
        text: 'The service time is longer than a day.',
        nextStep: 'Write 1,440 minutes (24 hours) or fewer, then upload the file again.',
      },
    },
    unreadable: {
      date: 'Write it as day/month/year, such as 05/01/2027, then upload the file again.',
      time: 'Write hours and minutes only, such as 08:00, then upload the file again.',
      number:
        'Write a number only, with no unit and no comma, such as 12.5, then upload the file again.',
      priority: 'Write a whole number from 1 to 5, then upload the file again.',
      yesNo: 'Write yes or no, then upload the file again.',
    },
    unknown: {
      text: 'This row has an error the app cannot describe.',
      nextStep:
        'Check the row, then upload the file again. If it keeps happening, tell your administrator.',
    },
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
