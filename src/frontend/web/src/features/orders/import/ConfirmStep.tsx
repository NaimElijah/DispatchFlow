import { Alert, Button, Group, Loader, Stack, Text } from '@mantine/core'
import { useQueryClient } from '@tanstack/react-query'
import { useEffect, useId, useMemo, useRef, useState } from 'react'
import { Trans, useTranslation } from 'react-i18next'
import { ProblemMessage } from '../../../components/ProblemMessage.tsx'
import { RequestError, type RequestFailure } from '../../../lib/problems.ts'
import { AskingStatus } from './AwaitedConfirmation.tsx'
import classes from './ImportScreen.module.css'
import {
  explainFailedConfirmation,
  isUnanswered,
  mayBeImportedText,
  NOTHING_TO_IMPORT,
  toFailureWithTryAgain,
  findPreviewEndReason,
  useConfirmOrderImport,
  useDiscardOrderImport,
  useImportCallPending,
  useImportCallSent,
  type OrderImportOutcome,
  type OrderImportPreview,
  type PreviewEnd,
  type RejectedImportRow,
  type SentConfirmation,
} from './orderImport.ts'
import { forgetSeenConfirmations } from './unseenConfirmation.ts'

/**
 * Returns the failure to show beside the button that was pressed: one that doesn't end the preview,
 * such as a lost connection. `undefined` for no error, for a bug, and for a refusal that ends the
 * preview or lists its rows, which the screen shows itself.
 */
function findFailureToShow(error: Error | null): RequestFailure | undefined {
  if (!(error instanceof RequestError) || findPreviewEndReason(error.failure) !== undefined) {
    return undefined
  }
  const { failure } = error
  return failure.kind === 'refused' && failure.problem.code === NOTHING_TO_IMPORT
    ? undefined
    : failure
}

/** What the screen does with a confirmation's answer. */
export interface ConfirmationHandlers {
  /** Called with what it imported and the rows it left out, which replace the preview's. */
  readonly onConfirmed: (outcome: OrderImportOutcome) => void
  /** Called when no row is valid now, with each row by its number and reasons; the preview stays. */
  readonly onNothingToImport: (rejected: RejectedImportRow[]) => void
  /** Called when the preview has ended, and can be neither confirmed nor discarded. */
  readonly onEnded: (end: PreviewEnd) => void
  /**
   * Called when it got no answer (see {@link isUnanswered}), with how it failed: the import may be
   * stored, and only the core knows.
   */
  readonly onUnanswered: (failure: RequestFailure) => void
  /**
   * Called when a rule refused it and the preview stays: the core compares the version before any
   * rule, so no earlier confirmation was stored either.
   */
  readonly onRefused: () => void
}

/**
 * Sends a preview's confirmation, unless another of the import's calls is on its way, and tells the
 * screen what its answer says. An answer that comes once the screen was left tells nobody: the screen
 * finds it as it opens again (`unseenConfirmation.ts`).
 *
 * @param confirmation the preview to confirm, at the version the screen read
 * @param handlers what the screen does with the answer
 * @returns the call, and `sendConfirmation`, which sends it
 */
function useSendConfirmation(
  confirmation: SentConfirmation,
  { onConfirmed, onNothingToImport, onEnded, onUnanswered, onRefused }: ConfirmationHandlers,
) {
  const confirm = useConfirmOrderImport()
  const callSent = useImportCallSent()
  const sendConfirmation = () => {
    if (callSent()) {
      return
    }
    confirm.mutate(confirmation, {
      onSuccess: onConfirmed,
      onError: (error) => {
        if (!(error instanceof RequestError)) {
          return
        }
        const refusal = explainFailedConfirmation(error)
        if (refusal.kind === 'ended') {
          onEnded(refusal.why)
        } else if (refusal.kind === 'nothingToImport') {
          onNothingToImport(refusal.rejected)
        } else if (refusal.kind === 'unanswered') {
          onUnanswered(error.failure)
        } else if (refusal.kind === 'refused') {
          onRefused()
        }
      },
    })
  }
  return { confirm, sendConfirmation }
}

/** What confirming does with the preview on screen, and what the screen does with its answer. */
export interface ConfirmImportProps extends ConfirmationHandlers {
  readonly preview: OrderImportPreview
  /** The preview's `ETag`, as the upload or the read answered it. */
  readonly etag: string
  /** When the preview's hour ends, on the browser's own clock. */
  readonly endsAtMs: number
  /**
   * The uploaded file's name, or words that stand for it once the screen was left; the hint names
   * it, so the file confirmed is never in doubt.
   */
  readonly fileName: string
  /**
   * How the last confirmation failed while the screen was left, shown until another is sent, or
   * `undefined` when there is no such failure to show.
   */
  readonly failureWhileAway: RequestFailure | undefined
  /**
   * Whether a confirmation already answered that no row is valid now (FR-413). The button then
   * waits for a new upload or a discard, though a later confirmation could find a row valid again,
   * such as once a colleague moves an order off a full date.
   */
  readonly hasNothingToImport: boolean
  /**
   * Whether the core is being asked what became of the preview, or asking failed, which the screen
   * says itself: a failure here waits until the core has said that the preview is still one, and so
   * does the button, since the way on is the screen's own Try again.
   */
  readonly isOutcomeUnknown: boolean
  /** Whether an earlier confirmation may be stored after all: a failure here then warns of it. */
  readonly mayBeImported: boolean
}

/**
 * *Confirm import*, the side column's main action (FR-204, ADR-086, ADR-172), with how many rows of
 * which file it should import and how many it leaves out, by the preview's check. While it is on
 * its way, a status line says so (NFR-46). It is disabled, with why, when every row is rejected, or
 * a confirmation found none valid: the core still checks (ADR-172 decision 1). It waits, too, while
 * it isn't known what became of the preview. It sends the preview's version as `If-Match` (BR-76),
 * and never while another of the import's calls is on its way. A failure that neither ends the
 * preview nor lists rows shows here, told as a read's failure is, so it offers Try again after any
 * failure but a refusal. That is safe: a confirmation that was stored moved the version, so a
 * second one is refused, and the screen then reads the import again to say what became of it. While
 * one may be stored, the failure says so.
 */
export function ConfirmImport({
  preview,
  etag,
  endsAtMs,
  fileName,
  failureWhileAway,
  hasNothingToImport,
  isOutcomeUnknown,
  mayBeImported,
  ...handlers
}: ConfirmImportProps) {
  const { t } = useTranslation('orders')
  const queryClient = useQueryClient()
  const { confirm, sendConfirmation } = useSendConfirmation(
    { importId: preview.importId, etag, endsAtMs },
    handlers,
  )
  const callPending = useImportCallPending()
  const hintId = useId()
  const failure = isOutcomeUnknown
    ? undefined
    : confirm.isIdle
      ? failureWhileAway
      : findFailureToShow(confirm.error)
  const isEndSeen = failure !== undefined && !mayBeImported && !isUnanswered(failure)
  const shouldImport = preview.rows.length - preview.rejectedRows
  const failureShown = useRef<HTMLDivElement>(null)

  useEffect(() => {
    if (failure !== undefined) {
      failureShown.current?.focus()
    }
  }, [failure])

  // The preview stays, and the dispatcher read why nothing was imported: the next visit starts anew.
  useEffect(() => {
    if (isEndSeen) {
      forgetSeenConfirmations(queryClient)
    }
  }, [isEndSeen, queryClient])

  const hint =
    shouldImport === 0 ? (
      t('importScreen.confirm.noneToImport')
    ) : hasNothingToImport ? (
      t('importScreen.confirm.nothingNow')
    ) : (
      <>
        <Trans
          t={t}
          i18nKey="importScreen.confirm.shouldImport"
          count={shouldImport}
          values={{ fileName }}
          components={{ file: <bdi /> }}
        />
        {preview.rejectedRows > 0 &&
          ` ${t('importScreen.confirm.leavesOut', { count: preview.rejectedRows })}`}
      </>
    )

  return (
    <Stack gap="xs">
      <Button
        fullWidth
        size="md"
        onClick={sendConfirmation}
        disabled={
          shouldImport === 0 ||
          hasNothingToImport ||
          isOutcomeUnknown ||
          (callPending && !confirm.isPending)
        }
        loading={confirm.isPending}
        aria-describedby={hintId}
      >
        {t('importScreen.confirm.button')}
      </Button>
      <Text id={hintId} size="sm" className={classes.hint}>
        {hint}
      </Text>
      {confirm.isPending && (
        <Group gap="xs" role="status">
          <Loader size="xs" />
          <Text size="sm">{t('importScreen.confirm.confirming')}</Text>
        </Group>
      )}
      {failure !== undefined && (
        <ProblemMessage
          ref={failureShown}
          operation="read"
          failure={failure}
          warning={mayBeImported ? mayBeImportedText(t, failure) : undefined}
          onRetry={sendConfirmation}
        />
      )}
    </Stack>
  )
}

/** The confirmation that got no answer, and what the screen does with the next one's. */
export interface LostConfirmationProps extends ConfirmationHandlers {
  /** The confirmation, to send again as it was. */
  readonly confirmation: SentConfirmation
  /** How it failed. */
  readonly failure: RequestFailure
}

/**
 * A confirmation that got no answer, of a preview the core calls gone. That is no proof that nothing
 * was stored: past the hour the core says so even while a confirmation that was in time is being
 * stored. So it warns that the orders may be in, and its *Try again* sends the confirmation again
 * rather than ask. The core lets that one wait for the first, then compares the version: a success, a
 * moved version or a rule's refusal says what became of the import. The message takes the focus, and
 * always offers *Try again*.
 */
export function LostConfirmation({ confirmation, failure, ...handlers }: LostConfirmationProps) {
  const { t } = useTranslation('orders')
  const { confirm, sendConfirmation } = useSendConfirmation(confirmation, handlers)
  const message = useRef<HTMLDivElement>(null)
  const lastFailure = findFailureToShow(confirm.error) ?? failure
  // After coming back no rows show, and so no Discard: without Try again only a reload would lead on.
  const shown = useMemo(() => toFailureWithTryAgain(lastFailure), [lastFailure])

  useEffect(() => {
    message.current?.focus()
  }, [shown, confirm.isPending])

  return confirm.isPending ? (
    <AskingStatus />
  ) : (
    <ProblemMessage
      ref={message}
      operation="read"
      failure={shown}
      warning={mayBeImportedText(t, shown)}
      onRetry={sendConfirmation}
    />
  )
}

/** Which preview discarding deletes, and what the screen does once it has, or once it ended. */
export interface DiscardImportProps {
  readonly importId: string
  /** The preview's `ETag`, as the upload or the read answered it. */
  readonly etag: string
  /** Called once the core has discarded the preview: the upload step returns. */
  readonly onDiscarded: () => void
  /** Called when the preview has ended, and can be neither confirmed nor discarded. */
  readonly onEnded: (end: PreviewEnd) => void
}

/**
 * *Discard*, beside the upload button (FR-399, NFR-31): it asks first, in place, beside what it
 * would delete, so the question needs no modal over the screen; then it sends
 * `discardOrderImport` with the preview's version (BR-76). The question takes the focus, and
 * *Keep it* hands it back to *Discard* (NFR-46). A failure that doesn't end the preview shows under
 * the question, with Try again unless it is a refusal.
 */
export function DiscardImport({ importId, etag, onDiscarded, onEnded }: DiscardImportProps) {
  const { t } = useTranslation('orders')
  const discard = useDiscardOrderImport()
  const callPending = useImportCallPending()
  const [isAsking, setIsAsking] = useState(false)
  const question = useRef<HTMLDivElement>(null)
  const discardButton = useRef<HTMLButtonElement>(null)
  const returnFocus = useRef(false)
  const failureShown = useRef<HTMLDivElement>(null)
  const callSent = useImportCallSent()
  const failure = findFailureToShow(discard.error)

  useEffect(() => {
    if (isAsking) {
      question.current?.focus()
    } else if (returnFocus.current) {
      returnFocus.current = false
      discardButton.current?.focus()
    }
  }, [isAsking])

  useEffect(() => {
    if (failure !== undefined) {
      failureShown.current?.focus()
    }
  }, [failure])

  const sendDiscard = () => {
    if (callSent()) {
      return
    }
    discard.mutate(
      { importId, etag },
      {
        onSuccess: onDiscarded,
        onError: (error) => {
          const end =
            error instanceof RequestError ? findPreviewEndReason(error.failure) : undefined
          if (end !== undefined) {
            onEnded(end)
          }
        },
      },
    )
  }

  if (!isAsking) {
    return (
      <Button
        ref={discardButton}
        variant="default"
        onClick={() => setIsAsking(true)}
        disabled={callPending}
      >
        {t('importScreen.discard.button')}
      </Button>
    )
  }
  return (
    <Alert
      ref={question}
      tabIndex={-1}
      color="yellow"
      title={t('importScreen.discard.question')}
      w="100%"
    >
      <Stack gap="xs">
        <Text size="sm">{t('importScreen.discard.explanation')}</Text>
        <Group gap="xs">
          <Button
            color="red"
            onClick={sendDiscard}
            loading={discard.isPending}
            disabled={callPending && !discard.isPending}
          >
            {t('importScreen.discard.yes')}
          </Button>
          <Button
            variant="default"
            disabled={discard.isPending}
            onClick={() => {
              returnFocus.current = true
              discard.reset()
              setIsAsking(false)
            }}
          >
            {t('importScreen.discard.no')}
          </Button>
        </Group>
        {failure !== undefined && (
          <ProblemMessage
            ref={failureShown}
            operation="read"
            failure={failure}
            onRetry={sendDiscard}
          />
        )}
      </Stack>
    </Alert>
  )
}
