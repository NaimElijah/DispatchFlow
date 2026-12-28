/**
 * The English strings of the Fleet area: its depots, its vehicles and its drivers, each with the form
 * that adds and changes one, a date's roster, and the words its lists share. The source of the
 * namespace's shape, which `he/fleet.ts` must match key for key.
 *
 * `list.changeNamed` names a row's button to a screen reader, and starts with the words the
 * button shows (WCAG 2.2 SC 2.5.3).
 */
export const fleet = {
  cancel: 'Cancel',
  list: {
    change: 'Change',
    changeNamed: 'Change {{name}}',
    status: 'Status',
    actions: 'Actions',
    active: 'Active',
    retired: 'Retired',
  },
  depots: {
    title: 'Depots',
    caption: 'Where routes start and end',
    loading: 'Loading the depots…',
    empty: 'No depot has been added yet.',
    add: 'Add depot',
    columns: {
      name: 'Depot',
      location: 'Location',
      hours: 'Opening hours',
    },
    noLocation: 'No location',
    noHours: 'Not set',
  },
  depotForm: {
    addTitle: 'Add a depot',
    changeTitle: 'Change <name>{{name}}</name>',
    name: 'Depot name',
    latitude: 'Latitude',
    latitudeHint: 'In degrees, such as 31.2586832.',
    longitude: 'Longitude',
    longitudeHint: 'In degrees, such as 34.7976453.',
    withoutLocation:
      'With no location, this depot starts and ends no route. You can save it now and add the location later.',
    hours: 'Opening hours',
    hoursHint: 'Leave both times empty if routes may leave and return at any time.',
    save: 'Save depot',
    saved: 'The depot is saved.',
    savedWithoutLocation:
      'The depot is saved. It starts and ends no route until it has a location.',
    partlySaved: 'The name and location are saved. The opening hours may not be.',
    reloadFailed:
      'The depots could not be read again. What you typed is still here. Press Reload to try again.',
  },
  vehicles: {
    title: 'Vehicles',
    caption: 'The vehicles that drive the routes',
    loading: 'Loading the vehicles…',
    empty: 'No vehicle has been added yet.',
    add: 'Add vehicle',
    active: 'Active vehicles: {{active}} of {{limit}}',
    full: 'The fleet has the most active vehicles it can: {{limit}}. A vehicle can be added only after another one is retired.',
    columns: {
      name: 'Vehicle',
      plate: 'Licence plate',
      weight: 'Weight capacity',
      volume: 'Volume capacity',
      startDepot: 'Start depot',
      endDepot: 'End depot',
    },
  },
  vehicleForm: {
    addTitle: 'Add a vehicle',
    changeTitle: 'Change <name>{{name}}</name>',
    name: 'Vehicle name',
    plate: 'Licence plate',
    plateHint: 'With or without spaces and hyphens.',
    weight: 'Weight capacity',
    volume: 'Volume capacity',
    startDepot: 'Start depot',
    endDepot: 'End depot',
    save: 'Save vehicle',
    saved: 'The vehicle is saved.',
    reloadFailed:
      'The vehicles could not be read again. What you typed is still here. Press Reload to try again.',
    noDepot:
      'A vehicle starts and ends its routes at a depot, and no depot is in use. Add a depot first.',
    toDepots: 'Go to the depots',
  },
  drivers: {
    title: 'Drivers',
    caption: 'The people who drive the routes',
    loading: 'Loading the drivers…',
    empty: 'No driver has been added yet.',
    add: 'Add driver',
    columns: {
      name: 'Driver',
      phone: 'Phone',
      shift: 'Default shift',
      vehicle: 'Default vehicle',
    },
    anonymized: 'Personal details removed',
    retiredVehicle: '<name>{{name}}</name> (retired)',
    unknownVehicle: 'Not in the fleet',
  },
  driverForm: {
    addTitle: 'Add a driver',
    changeTitle: 'Change <name>{{name}}</name>',
    account: 'Account',
    accountHint: 'The email address the driver signs in with.',
    name: 'Driver name',
    phone: 'Phone',
    shift: 'Default shift',
    shiftHint: 'The hours the driver gets on each date, unless the roster changes them.',
    vehicle: 'Default vehicle',
    vehicleNotInUse: "This driver's default vehicle is no longer in use. Choose another one.",
    save: 'Save driver',
    saved: 'The driver is saved.',
    reloadFailed:
      'The drivers could not be read again. What you typed is still here. Press Reload to try again.',
    noAccount:
      'No driver account is free: each one already has a driver. New accounts cannot be opened in this version of DispatchFlow.',
    noVehicle: 'A driver has a default vehicle, and no vehicle is in use. Add a vehicle first.',
    toVehicles: 'Go to the vehicles',
  },
  roster: {
    title: 'Roster for {{date}}',
    heading: 'Roster for <date>{{date}}</date>',
    onShift: 'Drivers on shift: {{drivers}} · Vehicles: {{vehicles}}',
    caption: 'Who works on this date, when, and with which vehicle',
    loading: 'Loading the roster…',
    empty: 'No driver is on this date yet.',
    pastEmpty: 'No driver was on this date.',
    pastDate: 'This date has passed, so its roster can no longer be changed.',
    columns: {
      driver: 'Driver',
      vehicle: 'Vehicle',
      weight: 'Max kg',
      volume: 'Max litres',
      depots: 'Start and end depot',
      shift: 'Shift',
    },
    vehicleNotSet: 'Not chosen yet',
    noVehicle: 'No vehicle',
    unknownDriver: 'Not on the drivers list',
    status: {
      onShift: 'On shift',
      notADriver: 'No active driver account',
    },
    tiles: {
      depot: 'Depot',
      noHours: 'No opening hours',
      capacity: 'Fleet capacity',
      earliestStart: 'Earliest shift start',
    },
    unrostered: 'Drivers who are not on this date yet, with their defaults',
    fill: 'Fill from defaults',
    filled: 'Drivers filled from their defaults: {{filled}}.',
    nothingToFill: 'There was nothing left to fill from the defaults.',
    noDriverInUse: 'There are no active drivers, so there was nothing to fill.',
    skipped: 'Drivers skipped: {{skipped}}.',
    skippedNextStep:
      'You can change their default shift or vehicle, which counts for other dates too. Then come back to this date and fill again.',
    skippedAccount:
      "This driver's account is not an active driver account. Ask your administrator, then fill again.",
    toDrivers: 'Go to the drivers',
    failedAfterLeaving:
      'A change to the roster for {{date}} may not have been saved. Open that date to check it.',
  },
} as const
