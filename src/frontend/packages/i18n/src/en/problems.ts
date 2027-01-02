/**
 * What to say when the app and the server disagree on the contract: the server could not take a
 * request, or refused a field that the form doesn't have.
 */
const appMismatch = {
  text: 'The app and the server do not match.',
  nextStep: 'Reload the page to get the latest version of the app, then try again.',
} as const

/**
 * What a refused request means and what the user can do next, one entry per code, for both apps
 * (NFR-69, NFR-143, NFR-144, ADR-043). Each code has its `text` and its `nextStep`, which screens
 * show in place of the code: none shows the code itself. The roster fill's list of skipped drivers
 * shows the `text` alone, with one next step of its own for them all. Only `NOT_AN_ACTIVE_DRIVER`
 * has other words there, `roster.skippedAccount` in `en/fleet.ts`.
 *
 * This is the one table the shared components read: an area adds the refusals its screens can meet
 * under a comment naming the area. A code with no entry shows the general text. An import's row
 * errors and a solve's failure reasons have tables of their own, `importErrors` in `en/orders.ts`
 * and `solveFailures` in `en/planning.ts`. The source of the namespace's shape, which
 * `he/problems.ts` must match.
 */
export const problems = {
  codes: {
    // The contract's own codes (contracts/client-api/v1, Problem).
    INVALID_REQUEST: {
      text: 'Some of what was sent could not be accepted.',
      nextStep: 'Correct the marked fields, then save again.',
    },
    ACCESS_TOKEN_REFUSED: {
      text: 'Your sign-in has ended.',
      nextStep: 'Sign in again to continue.',
    },
    NOT_FOUND: {
      text: 'This record no longer exists.',
      nextStep: 'Go back to the list and open it again.',
    },
    STALE_VERSION: {
      text: 'Someone else changed this after it was opened here, so your changes were not saved.',
      nextStep:
        'Your changes are still on the screen. Reload to see the record as it is now, then make your changes again.',
    },
    TRY_AGAIN_LATER: {
      text: 'The server is busy and could not finish this just now.',
      nextStep: 'Try again in a few seconds.',
    },
    UNEXPECTED_ERROR: {
      text: 'Something went wrong on the server. Your change may have been saved.',
      nextStep: 'Reload the page to check, before you send it again.',
    },
    BODY_TOO_LARGE: {
      text: 'What was sent is too large.',
      nextStep: 'Send something smaller, such as a smaller file.',
    },
    NO_SUCH_OPERATION: appMismatch,
    METHOD_NOT_ALLOWED: appMismatch,
    NOT_ACCEPTABLE: appMismatch,
    UNSUPPORTED_MEDIA_TYPE: appMismatch,
    // A 400's items: each names a field, a parameter or the whole request.
    UNREADABLE_BODY: appMismatch,
    UNKNOWN_PROPERTY: appMismatch,
    DUPLICATE_PROPERTY: appMismatch,
    WRONG_TYPE: appMismatch,
    MISSING_PARAMETER: appMismatch,
    REQUIRED: {
      text: 'This is required.',
      nextStep: 'Fill it in.',
    },
    WRONG_SIZE: {
      text: 'This is too long or too short.',
      nextStep: 'Change its length, then save again.',
    },
    TOO_SMALL: {
      text: 'This is less than the smallest value allowed.',
      nextStep: 'Enter a larger value.',
    },
    TOO_LARGE: {
      text: 'This is more than the largest value allowed.',
      nextStep: 'Enter a smaller value.',
    },
    WRONG_FORMAT: {
      text: 'This is not in the expected form.',
      nextStep: 'Check what was entered and correct it.',
    },
    INVALID_VALUE: {
      text: 'This value is not allowed.',
      nextStep: 'Enter or choose another value.',
    },
    // The shared kernel's refusals, which belong to no one area.
    NONEXISTENT_LOCAL_TIME: {
      text: 'This time does not exist on that day: the clock skips that hour when summer time starts.',
      nextStep: 'Choose a time outside the skipped hour.',
    },
    OUTSIDE_THE_DAY: {
      text: 'This time falls outside the day.',
      nextStep: 'Choose a time within that day.',
    },
    INVALID_TIME_WINDOW: {
      text: 'The window ends before it starts.',
      nextStep: 'Choose an end time later than the start time.',
    },
    INVALID_PHONE_NUMBER: {
      text: 'This is not a valid phone number.',
      nextStep: 'Enter the full number with its area code, such as 050-001-2345.',
    },
    NON_POSITIVE_QUANTITY: {
      text: 'The amount must be more than zero.',
      nextStep: 'Enter an amount greater than zero.',
    },
    QUANTITY_OUT_OF_RANGE: {
      text: 'This amount is too large, or has more than two decimals.',
      nextStep: 'Enter a smaller amount, with at most two decimals.',
    },
    TEXT_TOO_LONG: {
      text: 'This text is too long.',
      nextStep: 'Shorten it to {{maxLength}} characters or fewer.',
    },
    TEXT_HAS_FORBIDDEN_CHARACTERS: {
      text: 'This text has characters that cannot be stored.',
      nextStep: 'Remove any unusual characters, then save again.',
    },
    DATE_OUT_OF_RANGE: {
      text: 'This date is too far in the past or the future.',
      nextStep: 'Choose a nearer date.',
    },
    PRIORITY_OUT_OF_RANGE: {
      text: 'This priority is outside the range allowed.',
      nextStep: 'Choose a priority from the range the field shows.',
    },
    INVALID_COORDINATES: {
      text: 'This is not a point on the map.',
      nextStep: 'Place the location again.',
    },
    // Fleet: adding a depot and changing one.
    BLANK_DEPOT_NAME: {
      text: 'A depot name is needed.',
      nextStep: 'Enter the name, then save again.',
    },
    INVALID_DEPOT_HOURS: {
      text: 'The closing time is not later than the opening time.',
      nextStep: 'Choose a closing time later than the opening time.',
    },
    UNKNOWN_DEPOT: {
      text: 'This depot is no longer in use.',
      nextStep: 'Choose a depot that is in use.',
    },
    // Fleet: adding a vehicle and changing one.
    BLANK_VEHICLE_NAME: {
      text: 'A vehicle name is needed.',
      nextStep: 'Enter the name, then save again.',
    },
    INVALID_PLATE: {
      text: 'A licence plate has 1 to 10 Latin letters or digits.',
      nextStep: 'Check the plate. Spaces and hyphens are fine.',
    },
    FLEET_FULL: {
      text: 'The fleet already has the most active vehicles it can: {{limit}}.',
      nextStep: 'A vehicle can be added only after another one is retired.',
    },
    DUPLICATE_VEHICLE_NAME: {
      text: 'Another active vehicle already has this name, or one that looks the same.',
      nextStep: 'Choose another name.',
    },
    DUPLICATE_PLATE: {
      text: 'Another active vehicle already has this licence plate.',
      nextStep: 'Check the plate. The vehicle may be on the list already.',
    },
    UNKNOWN_VEHICLE: {
      text: 'This vehicle is not in the fleet.',
      nextStep: 'Close the form, and choose a vehicle from the list.',
    },
    VEHICLE_NOT_ACTIVE: {
      text: 'This vehicle is no longer in use.',
      nextStep: 'Choose a vehicle that is in use.',
    },
    // Fleet: a date's roster.
    VEHICLE_ALREADY_ASSIGNED: {
      text: 'Another driver already has this vehicle on that date.',
      nextStep: 'Choose another vehicle, or take it off the other driver first.',
    },
    DRIVER_NOT_ROSTERED: {
      text: 'This driver has no shift on that date.',
      nextStep: 'Give the driver a shift first, then choose the vehicle.',
    },
    DRIVER_ALREADY_HAS_VEHICLE: {
      text: 'This driver already has another vehicle on that date.',
      nextStep: 'Choose “No vehicle” and save, then choose the new vehicle.',
    },
    // Fleet: registering a driver and changing one.
    BLANK_DRIVER_NAME: {
      text: 'A driver name is needed.',
      nextStep: 'Enter the name, then save again.',
    },
    INVALID_SHIFT: {
      text: 'The shift does not end after it starts.',
      nextStep: 'Choose an end time later than the start time, on the same day.',
    },
    DRIVER_ALREADY_REGISTERED: {
      text: 'This account already has a driver.',
      nextStep:
        'Look for the driver in the list below. To add someone else, choose another account.',
    },
    NOT_AN_ACTIVE_DRIVER: {
      text: 'This driver is no longer in use, or their account may no longer drive.',
      nextStep: 'Choose another account or driver.',
    },
    // Customers & Orders: registering a customer and changing one, such as placing its location by hand.
    INVALID_DAILY_WINDOW: {
      text: 'The delivery window ends before it starts.',
      nextStep: 'Choose an end time later than the start time.',
    },
    BLANK_CONTACT_NAME: {
      text: 'A name is needed.',
      nextStep: 'Enter the name, then save again.',
    },
    BLANK_ADDRESS: {
      text: 'A customer address is needed.',
      nextStep: "Enter the customer's address, then save again.",
    },
    CUSTOMER_RETIRED: {
      text: 'This customer has been retired, so it can no longer be changed or get new orders.',
      nextStep: 'If deliveries to this address go on, add it as a new customer.',
    },
    CUSTOMER_ANONYMIZED: {
      text: "This customer's personal details were removed at the end of their retention, so it can no longer be changed or get new orders.",
      nextStep: 'If deliveries to this address go on, add it as a new customer.',
    },
    OUTSIDE_SERVICE_AREA: {
      text: 'This point is outside the area the company delivers to.',
      nextStep: 'Place the location inside the service area on the map.',
    },
    // Customers & Orders: placing an order.
    NO_SERVICE_TIME: {
      text: 'This order has no service time, and its customer has no default one.',
      nextStep: "Enter the order's service time, then save again.",
    },
    SERVICE_TIME_TOO_LONG: {
      text: 'This service time is longer than a day.',
      nextStep: 'Enter 1,440 minutes (24 hours) or fewer.',
    },
    DUPLICATE_ORDER_REFERENCE: {
      text: 'Another order on {{date}} already has this reference.',
      nextStep: 'Check the reference, or leave it empty.',
    },
    DATE_FULL: {
      text: 'The date {{date}} already holds the most orders a day can take: {{limit}}.',
      nextStep: 'Choose another date.',
    },
    DATE_TOO_FAR_AHEAD: {
      text: 'The date {{date}} is more than a year away.',
      nextStep: 'Check the year. The latest date you can choose is {{latest}}.',
    },
    // Customers & Orders: uploading an orders file, which the reader refuses whole. `column` is
    // the column's name as the import screen shows it, never its key alone; `header` is the header
    // a file must write, the core's own, and `columns` every header a file needs (ADR-043).
    IMPORT_FILE_IS_A_WORKBOOK: {
      text: 'This file is an Excel workbook, which the import cannot read.',
      nextStep: 'In Excel, save it as "CSV UTF-8", then upload that file.',
    },
    IMPORT_FILE_HAS_FORBIDDEN_BYTES: {
      text: 'This file is saved as UTF-16, or holds an empty character, so it cannot be read.',
      nextStep: 'Save it again as "CSV UTF-8", then upload it.',
    },
    IMPORT_FILE_NOT_UTF8: {
      text: 'This file is not saved as UTF-8, so its Hebrew cannot be read.',
      nextStep: 'Save it again as "CSV UTF-8", then upload it.',
    },
    IMPORT_FILE_EMPTY: {
      text: 'This file holds no order rows.',
      nextStep:
        'Check that this is the right file, put the orders under its header, then upload it.',
    },
    IMPORT_FILE_NO_HEADER: {
      text: 'The first line of this file names no column.',
      nextStep: 'Put the column names on the first line, then upload the file again.',
    },
    IMPORT_FILE_UNKNOWN_COLUMN: {
      text: 'Column {{position}} of the header has a name the import does not know.',
      nextStep:
        'Rename that column to one the import knows, or remove it, then upload the file again. Every file needs: {{columns}}.',
    },
    IMPORT_FILE_REPEATED_COLUMN: {
      text: 'The header names the column {{column}} twice.',
      nextStep: 'Keep one of the two columns, then upload the file again.',
    },
    IMPORT_FILE_MISSING_COLUMN: {
      text: 'The header has no {{column}} column, which every file needs.',
      nextStep: 'Add a column headed {{header}}, with its values, then upload the file again.',
    },
    IMPORT_FILE_MALFORMED: {
      text: 'Row {{row}} has a quote mark left open or not doubled, or a line break inside a cell.',
      nextStep:
        "Check that row's quote marks and line breaks, fix them, then upload the file again.",
    },
    IMPORT_FILE_LINE_TOO_LONG: {
      text: 'Line {{row}} of the file is longer than {{limit}} characters.',
      nextStep: 'Shorten that line, then upload the file again.',
    },
    IMPORT_FILE_TOO_MANY_ROWS: {
      text: 'This file holds more than {{limit}} order rows.',
      nextStep:
        'Split it into files of at most {{limit}} rows, each with the header row, and upload each one.',
    },
    // Customers & Orders: confirming or discarding a preview (FR-399, FR-413). A `ROW_REFUSED` is
    // one item of a `NOTHING_TO_IMPORT`: the import screen words its `reason` as a row's error.
    IMPORT_ALREADY_CONFIRMED: {
      text: 'This preview was confirmed already: its orders are in.',
      nextStep:
        'Do not upload its file again. If some of its rows were rejected, upload only the rows you fix, in a file of their own.',
    },
    IMPORT_DISCARDED: {
      text: 'This preview was discarded, so nothing was imported from it.',
      nextStep: 'To import its file, upload it again.',
    },
    IMPORT_EXPIRED: {
      text: 'This preview has expired: a preview is kept for one hour.',
      nextStep: 'Upload its file again to check it anew, then confirm it.',
    },
    ENCODING_NOT_CONFIRMED: {
      text: 'This file is not saved as UTF-8, so it was not imported.',
      nextStep: 'Save it again as "CSV UTF-8", then upload it.',
    },
    NOTHING_TO_IMPORT: {
      text: 'Nothing was imported: no row is valid now.',
      nextStep: 'Fix the rows, then upload the file again.',
    },
    ROW_REFUSED: {
      text: 'Row {{row}} is rejected.',
      nextStep: 'Fix the row, then upload the file again.',
    },
    // Planning: opening a date's plan and requesting its solve.
    DATE_IN_PAST: {
      text: 'The date {{date}} has already passed.',
      nextStep: 'Choose today or a later date.',
    },
    PLAN_ALREADY_EXISTS: {
      text: 'There is already a plan for {{date}}.',
      nextStep: 'Reload the page to open it.',
    },
    PLAN_NOT_DRAFT_OR_READY: {
      text: 'Routes cannot be planned while this plan is in its current state.',
      nextStep:
        'If its routes are already being planned, wait for that to finish. Otherwise, choose another date.',
    },
    SOLVE_QUEUE_FULL: {
      text: 'The queue is full: it holds at most {{limit}} waiting requests to plan routes.',
      nextStep: 'Try again once one of them has started.',
    },
    // Planning: reading a route's line along the roads.
    ROAD_NETWORK_UNAVAILABLE: {
      text: "The road service could not be reached, so the route's line could not be drawn.",
      nextStep:
        'Try again in a minute. If it fails again, a stop may be off every road: check its location.',
    },
    // Raised only by the app's own checks, before anything is sent.
    INCOMPLETE_TIME_WINDOW: {
      text: 'The window has only one of its two times.',
      nextStep: 'Fill in both times, or leave both empty.',
    },
    INCOMPLETE_LOCATION: {
      text: 'Only one of the two coordinates is filled in.',
      nextStep: 'Fill in both coordinates, or leave both empty.',
    },
    COORDINATE_TOO_LARGE: {
      text: 'The largest value allowed here is {{limit}} degrees.',
      nextStep: 'Check the value, and enter it in decimal degrees, as in the example.',
    },
    NOT_A_WHOLE_NUMBER: {
      text: 'This must be a whole number.',
      nextStep: 'Enter a number with no decimals.',
    },
    SERVICE_TIME_NEEDS_WINDOW: {
      text: 'A service time needs a delivery window.',
      nextStep: "Fill in the window's two times, or leave the service time empty.",
    },
  },
  unknown: {
    text: 'Something went wrong.',
    nextStep: 'Try again. If it keeps happening, tell your administrator.',
  },
  mismatch: appMismatch,
  network: {
    text: 'The server could not be reached.',
    nextStep: 'Check the internet connection, then try again.',
  },
  create: {
    network: {
      text: 'No answer came from the server, so this may already be saved.',
      nextStep: 'Check the internet connection. Saving again may store it twice.',
    },
    unexpected: {
      text: 'Something went wrong on the server, and this may already be saved.',
      nextStep: 'Saving again may store it twice.',
    },
    stale: {
      text: 'The list changed after this form was opened, so nothing was saved this time.',
      nextStep:
        'Check the list below: an earlier save of yours may have stored it. If it is there, press Cancel. If not, reload, then save again.',
    },
  },
  reference: 'Reference: <id>{{traceId}}</id>',
} as const
