/**
 * The English strings of the Fleet area: its depots and its vehicles, each with the form that adds
 * and changes one, and the words its lists share. The source of the namespace's shape, which
 * `he/fleet.ts` must match key for key.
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
} as const
