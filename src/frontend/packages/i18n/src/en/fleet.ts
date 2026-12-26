/**
 * The English strings of the Fleet area: its depots and the form that adds and changes one. The
 * source of the namespace's shape, which `he/fleet.ts` must match key for key.
 *
 * `depots.changeNamed` names a row's button to a screen reader, and starts with the words the
 * button shows (WCAG 2.2 SC 2.5.3).
 */
export const fleet = {
  depots: {
    title: 'Depots',
    caption: 'Where routes start and end',
    loading: 'Loading the depots…',
    empty: 'No depot has been added yet.',
    add: 'Add depot',
    change: 'Change',
    changeNamed: 'Change {{name}}',
    columns: {
      name: 'Depot',
      location: 'Location',
      hours: 'Opening hours',
      status: 'Status',
      actions: 'Actions',
    },
    noLocation: 'No location',
    noHours: 'Not set',
    active: 'Active',
    retired: 'Retired',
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
    cancel: 'Cancel',
    saved: 'The depot is saved.',
    savedWithoutLocation:
      'The depot is saved. It starts and ends no route until it has a location.',
    partlySaved: 'The name and location are saved. The opening hours are not.',
    reloadFailed:
      'The depots could not be read again. What you typed is still here. Check the internet connection, then press Reload again.',
  },
} as const
