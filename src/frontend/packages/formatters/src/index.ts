/**
 * How both apps show dates, times and quantities: in Israel's time, `Asia/Jerusalem`, whatever the
 * device's own zone (ADR-088), as DD/MM/YYYY and on a 24-hour clock in both interface languages,
 * with weights in kilograms, volumes in litres and distances in kilometres (NFR-68, ADR-089, TS §12).
 *
 * Display only. Date arithmetic, such as the minutes left before an import preview expires, is the
 * screens' own, with date-fns 4 (TS §10).
 *
 * Only the web app uses it so far: the phone app takes it once it joins the pnpm workspace.
 *
 * @module @dispatchflow/formatters
 */
export {
  formatInstantDate,
  formatInstantDateTime,
  formatInstantTime,
  formatInstantTimeOn,
  formatLocalDate,
  formatLocalTime,
  formatTimeRange,
  isLocalDate,
  isLocalTime,
  ISRAEL_TIME_ZONE,
  israelDateOf,
  type TimeOnDate,
} from './dates.ts'
export {
  formatDistance,
  formatDuration,
  formatNumber,
  formatQuantity,
  unitSymbol,
  type Unit,
} from './quantities.ts'
