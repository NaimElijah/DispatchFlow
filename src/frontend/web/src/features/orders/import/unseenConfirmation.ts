import { useQueryClient, type Mutation, type QueryClient } from '@tanstack/react-query'
import { useCallback, useState, useSyncExternalStore } from 'react'
import {
  CONFIRM_CALL_KEY,
  confirmationRefusalOf,
  type OrderImportOutcome,
  type SentConfirmation,
} from './orderImport.ts'

/*
 * A confirmation whose end no dispatcher has seen, because they left the screen first or its answer
 * was lost (#515). It stays in TanStack Query's mutation cache, in memory only (NFR-230), until its
 * end was on the screen: without it, the screen would open empty, and a file uploaded again could add
 * its orders twice (ADR-172). It holds IDs, a version, an instant, row numbers and codes, never a cell
 * of the file or its name.
 */

/** The confirmations nobody has seen the end of, in the order they were sent. */
function unseenConfirmations(queryClient: QueryClient) {
  return queryClient
    .getMutationCache()
    .findAll({ mutationKey: CONFIRM_CALL_KEY }) as unknown as Mutation<
    OrderImportOutcome,
    Error,
    SentConfirmation
  >[]
}

/** A confirmation sent before the screen was left, as the screen finds it on opening. */
export interface ConfirmationWhileAway {
  readonly sent: SentConfirmation
  readonly isPending: boolean
  /** What it imported, once it did. */
  readonly outcome: OrderImportOutcome | undefined
  /** How it failed, once it did. */
  readonly error: Error | null
}

/**
 * The last confirmation whose end was unseen as the screen opened, followed until it ends, or
 * `undefined` when there was none. One the screen sends later is not told: its answer reaches the
 * screen itself. {@link forgetSeenConfirmations} doesn't take it from the screen that shows it.
 */
export function useConfirmationWhileAway(): ConfirmationWhileAway | undefined {
  const queryClient = useQueryClient()
  const [confirmation] = useState(() => unseenConfirmations(queryClient).at(-1))
  const subscribe = useCallback(
    (onChange: () => void) => queryClient.getMutationCache().subscribe(onChange),
    [queryClient],
  )
  const state = useSyncExternalStore(subscribe, () => confirmation?.state)
  return state?.variables === undefined
    ? undefined
    : {
        sent: state.variables,
        isPending: state.status === 'pending',
        outcome: state.data,
        error: state.error,
      }
}

/**
 * Drops every confirmation that ended, once the screen shows how, or once another file took the
 * preview's place. One still on its way stays.
 */
export function forgetSeenConfirmations(queryClient: QueryClient): void {
  for (const confirmation of unseenConfirmations(queryClient)) {
    if (confirmation.state.status !== 'pending') {
      queryClient.getMutationCache().remove(confirmation)
    }
  }
}

/**
 * Whether a confirmation that got no answer may be stored, or be running still. Only a later
 * confirmation settles it, since each waits for the one before it and then compares the version, and
 * a core too busy for that says nothing of it. A read doesn't: past the preview's hour the core calls
 * it gone even while a confirmation that was in time is being stored.
 */
export function hasUnansweredConfirmation(queryClient: QueryClient): boolean {
  return unseenConfirmations(queryClient).reduce((isUnanswered, { state }) => {
    if (state.error === null) {
      return state.status === 'pending' && isUnanswered
    }
    const { kind } = confirmationRefusalOf(state.error)
    return kind === 'unanswered' || (kind === 'notDone' && isUnanswered)
  }, false)
}
