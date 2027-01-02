/**
 * The English strings of the shared components every area's screens are built from: form fields,
 * the save button, the saved notice, a failed call's message, the date pickers and the map. The
 * source of the namespace's shape, which `he/common.ts` must match key for key.
 *
 * `withUnit` names a number field with its unit, and `timeOfDay` names a time field's two boxes
 * after the field, so a screen reader says which time they set.
 *
 * `map` names the map and its buttons, which MapLibre would otherwise label in English.
 * `poweredByEsri` is Esri's own wording (ADR-173 decision 6), so it stays English in Hebrew too.
 */
export const common = {
  save: 'Save',
  close: 'Close',
  reload: 'Reload',
  tryAgain: 'Try again',
  withUnit: '{{label}} ({{unit}})',
  timeOfDay: {
    hours: '{{label}}, hours',
    minutes: '{{label}}, minutes',
  },
  timeWindow: {
    start: 'From',
    end: 'To',
  },
  select: {
    nothingFound: 'Nothing matches',
  },
  calendar: {
    monthLevelControl: 'Choose a month',
    yearLevelControl: 'Choose a year',
    nextMonth: 'Next month',
    previousMonth: 'Previous month',
    nextYear: 'Next year',
    previousYear: 'Previous year',
    nextDecade: 'Next decade',
    previousDecade: 'Previous decade',
  },
  map: {
    name: 'Map',
    zoomIn: 'Zoom in',
    zoomOut: 'Zoom out',
    resetNorth: 'Drag to rotate the map, click to turn north up',
    toggleAttribution: 'Show or hide the map credits',
    marker: 'Map marker',
    closePopup: 'Close popup',
    poweredByEsri: 'Powered by Esri',
  },
} as const
