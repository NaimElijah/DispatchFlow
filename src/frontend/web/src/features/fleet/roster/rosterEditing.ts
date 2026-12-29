import type { Answer } from '../../../lib/coreCalls.ts'
import type { DeliveryDate } from '../../../lib/deliveryDate.ts'
import type { FleetRegister } from '../../../lib/useFleetRegister.ts'
import type { DayRoster } from './rosterQueries.ts'
import type { RosterVersions } from './rosterVersions.ts'

/** What every row of a date's roster needs of the page around it, to be changed and saved. */
export interface RosterEditing {
  readonly date: DeliveryDate
  /** Whether the date has passed, so nothing on it can be changed any more (BR-142). */
  readonly isPast: boolean
  /** The roster as the rows show it, with its version. */
  readonly read: Answer<DayRoster>
  readonly register: FleetRegister
  /** The versions this screen's own changes moved the roster through. */
  readonly versions: RosterVersions
  /** Reads the roster, the drivers and the register again: the roster, or nothing if one failed. */
  readonly reread: () => Promise<Answer<DayRoster> | undefined>
  /** Called when the core refuses a change because midnight in Israel passed meanwhile. */
  readonly onDatePassed: () => void
}
