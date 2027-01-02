import { useState } from 'react'
import type { FormSave } from '../../components/form/useFormSending.ts'

/** A form's reload after a failed save, and the save as the form is to watch it meanwhile. */
export interface FormReload {
  /** Where the last reload is: `no` before one, after one that worked, and once a save starts. */
  readonly state: 'no' | 'underway' | 'failed'
  /**
   * How many reloads have worked, for an effect that moves the focus once the form is drawn anew.
   */
  readonly count: number
  /** Reads again; a press while it already does is ignored. */
  readonly reload: () => Promise<void>
  /** Forgets a reload that failed, as a save starts: a failure of that save is its own. */
  readonly forgetFailure: () => void
  /** The save, which counts as on its way while the reload reads, so the fields are locked. */
  readonly save: FormSave
}

/**
 * Reloads a form after a failed save. Until the records are read, the failure stays and the fields
 * are locked: an edit made meanwhile would be lost. A read that fails keeps the form's input, and
 * still offers the reload. One that works takes the failure away.
 *
 * @param save the form's save
 * @param reread reads the records again, takes from them what the next save needs, and says whether
 *   they could be read
 */
export function useFormReload(save: FormSave, reread: () => Promise<boolean>): FormReload {
  const [state, setState] = useState<FormReload['state']>('no')
  const [count, setCount] = useState(0)

  const reload = async () => {
    if (state === 'underway') {
      return
    }
    setState('underway')
    const isReread = await reread()
    setState(isReread ? 'no' : 'failed')
    if (isReread) {
      save.reset()
      setCount((reloads) => reloads + 1)
    }
  }

  return {
    state,
    count,
    reload,
    forgetFailure: () => setState('no'),
    save: {
      isPending: save.isPending || state === 'underway',
      error: save.error,
      // The failure goes once the reload has read, not as it is pressed.
      reset: () => undefined,
    },
  }
}
