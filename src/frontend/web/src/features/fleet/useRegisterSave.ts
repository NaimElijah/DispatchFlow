import { useQueryClient, type QueryKey } from '@tanstack/react-query'
import { useNotifySaved } from '../../components/useNotifySaved.ts'
import { fleetRegisterQueryKey } from '../../lib/useFleetRegister.ts'

const FLEET_REGISTER: readonly QueryKey[] = [fleetRegisterQueryKey]

/**
 * Sends a save of the fleet's records, then has what it changed read again whatever came of it. Once it
 * is stored the form stays busy until that read ends, so the next form opens with the new version;
 * then it says what was saved, and closes.
 *
 * @param onClose closes the form
 * @param changed the reads the save changes: the fleet register when left out
 * @returns what a form calls to save: `savedText` is the notice's text, already translated, and
 *   `send` sends the save. It rejects with what `send` rejected with, and then neither says anything
 *   nor closes the form.
 */
export function useRegisterSave(
  onClose: () => void,
  changed: readonly QueryKey[] = FLEET_REGISTER,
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
