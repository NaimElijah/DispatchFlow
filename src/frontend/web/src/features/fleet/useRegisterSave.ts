import { useQueryClient } from '@tanstack/react-query'
import { useNotifySaved } from '../../components/useNotifySaved.ts'
import { fleetRegisterQueryKey } from '../../lib/useFleetRegister.ts'

/**
 * Sends a save of the fleet register, then has the register read again whatever came of it. Once it
 * is stored the form stays busy until that read ends, so the next form opens with the new version;
 * then it says what was saved, and closes.
 *
 * @param onClose closes the form
 * @returns what a form calls to save: `savedText` is the notice's text, already translated, and
 *   `send` sends the save. It rejects with what `send` rejected with, and then neither says anything
 *   nor closes the form.
 */
export function useRegisterSave(onClose: () => void) {
  const queryClient = useQueryClient()
  const notifySaved = useNotifySaved()
  const rereadRegister = () => queryClient.invalidateQueries({ queryKey: fleetRegisterQueryKey })

  return async (savedText: string, send: () => Promise<unknown>) => {
    try {
      await send()
    } catch (error) {
      // Not waited for: the form shows the failure at once.
      void rereadRegister()
      throw error
    }
    await rereadRegister()
    notifySaved({ text: savedText })
    onClose()
  }
}
