import { useQueryClient, type QueryKey } from '@tanstack/react-query'
import { useNotifySaved } from '../../components/useNotifySaved.ts'
import { ROUTE_SHAPES_KEY } from '../../lib/routeShapesKey.ts'
import { fleetRegisterQueryKey } from '../../lib/useFleetRegister.ts'

/**
 * What a saved depot or vehicle changes: the register, and the routes' lines, since each runs from its
 * vehicle's start depot to its end depot as they are now.
 */
const REREAD_AFTER_A_DEPOT_OR_VEHICLE: readonly QueryKey[] = [
  fleetRegisterQueryKey,
  ROUTE_SHAPES_KEY,
]

/**
 * Sends a save of the fleet's records, then has what it changed read again whatever came of it.
 * Once the save is stored, the form stays busy until that read ends, so that the next form opens
 * with the new version. Then a notice says what was saved, and the form closes, even when the read
 * failed.
 *
 * @param onClose closes the form
 * @param changed the reads the save changes: when left out, those a depot's or a vehicle's save does
 * @returns what a form calls to save: `savedText` is the notice's text, already translated, and
 *   `send` sends the save. It rejects with what `send` rejected with, and then neither says anything
 *   nor closes the form.
 */
export function useSaveFleetRecord(
  onClose: () => void,
  changed: readonly QueryKey[] = REREAD_AFTER_A_DEPOT_OR_VEHICLE,
) {
  const queryClient = useQueryClient()
  const notifySaved = useNotifySaved()
  const reread = () =>
    Promise.all(changed.map((queryKey) => queryClient.invalidateQueries({ queryKey })))

  return async (savedText: string, send: () => Promise<unknown>) => {
    try {
      await send()
    } catch (error) {
      // Not waited for: the form shows the failure at once.
      void reread()
      throw error
    }
    await reread()
    notifySaved({ text: savedText })
    onClose()
  }
}
