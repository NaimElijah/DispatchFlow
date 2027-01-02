import type { Answer } from '../../../lib/coreCalls.ts'
import type { DeliveryDate } from '../../../lib/deliveryDate.ts'
import type { FleetRegister } from '../../../lib/useFleetRegister.ts'
import type { DayRoster } from './rosterQueries.ts'
import type { RosterVersions } from './rosterVersions.ts'

/** What every row of a date's roster needs of the page around it, to be changed and saved. */
export interface RosterEditing {
  readonly date: DeliveryDate
  /** Whether the date has passed, so a dispatcher can't change its roster any more (BR-142). */
  readonly isPast: boolean
  /**
   * The latest read of the roster that the page showed, with its version. A row that holds an edit
   * may still be at an older one.
   */
  readonly read: Answer<DayRoster>
  readonly register: FleetRegister
  /** The versions this screen's own changes moved the roster through. */
  readonly versions: RosterVersions
  /**
   * Reads the roster, the drivers and the register again, and gives the roster's answer, or nothing
   * if one of the three reads failed.
   */
  readonly reread: () => Promise<Answer<DayRoster> | undefined>
  /** Called when the core refuses a row's change because midnight in Israel passed meanwhile. */
  readonly onDatePassed: () => void
}
