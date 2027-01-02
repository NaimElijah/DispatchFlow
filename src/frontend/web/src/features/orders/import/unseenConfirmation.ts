import { useQueryClient, type Mutation, type QueryClient } from '@tanstack/react-query'
import { useCallback, useState, useSyncExternalStore } from 'react'
import {
  CONFIRM_CALL_KEY,
  explainFailedConfirmation,
  type OrderImportOutcome,
  type SentConfirmation,
} from './orderImport.ts'

/*
 * A confirmation whose end no dispatcher has seen, because they left the screen first or its answer
 * was lost. It stays in TanStack Query's mutation cache, in memory only (NFR-230), until its end
 * was on the screen (ADR-230): without it, the screen would open empty, and a file uploaded again
 * could add its orders twice (ADR-172). It holds IDs, a version, an instant, row numbers, reasons
 * as FR-417 allows them (codes, numbers, dates, times and customers' IDs), or how the call failed,
 * and never a name, an address or the file's name.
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

/** A confirmation sent before the screen was left, once it ended: what it imported, or its error. */
export type EndedConfirmation =
  | {
      readonly status: 'confirmed'
      readonly sent: SentConfirmation
      readonly outcome: OrderImportOutcome
    }
  | { readonly status: 'failed'; readonly sent: SentConfirmation; readonly error: Error }

/** A confirmation sent before the screen was left, as the screen finds it on opening. */
export type ConfirmationWhileAway = { readonly status: 'pending' } | EndedConfirmation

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
  if (state === undefined) {
    return undefined
  }
  const { variables: sent, data: outcome, error } = state
  if (sent !== undefined && outcome !== undefined) {
    return { status: 'confirmed', sent, outcome }
  }
  if (sent !== undefined && error !== null) {
    return { status: 'failed', sent, error }
  }
  return { status: 'pending' }
}

/**
 * Drops every confirmation that ended, once the screen shows how. One still on its way stays.
 */
export function forgetSeenConfirmations(queryClient: QueryClient): void {
  for (const confirmation of unseenConfirmations(queryClient)) {
    if (confirmation.state.status !== 'pending') {
      queryClient.getMutationCache().remove(confirmation)
    }
  }
}

/**
 * Whether a confirmation may be stored, or be running still: one is on its way, or one got no
 * answer and no later one has settled it. A later one, which waits for it and then compares the
 * version, settles it by a success, a moved version or a rule's refusal; a busy core, or any other
 * refusal, says nothing of it. On the screen a discard, or a read that says "confirmed", settles it
 * too (ADR-230). A read that says "gone" doesn't: past the preview's hour the core says so even
 * while a confirmation that was in time is being stored.
 */
export function hasUnansweredConfirmation(queryClient: QueryClient): boolean {
  return unseenConfirmations(queryClient).reduce((isUnanswered, { state }) => {
    if (state.error === null) {
      return state.status === 'pending'
    }
    const { kind } = explainFailedConfirmation(state.error)
    return kind === 'unanswered' || (kind === 'notDone' && isUnanswered)
  }, false)
}
