/**
 * The English strings of the Fleet area: its depots and the form that adds and changes one, and the
 * words its lists share. The source of the namespace's shape, which `he/fleet.ts` must match key for
 * key.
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
    partlySaved: 'The name and location are saved. The opening hours are not.',
  },
} as const
