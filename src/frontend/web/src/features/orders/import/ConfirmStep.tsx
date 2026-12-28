import { Alert, Button, Group, Loader, Stack, Text } from '@mantine/core'
import { useEffect, useId, useRef, useState } from 'react'
import { Trans, useTranslation } from 'react-i18next'
import { ProblemMessage } from '../../../components/ProblemMessage.tsx'
import { RequestError, type RequestFailure } from '../../../lib/problems.ts'
import classes from './ImportScreen.module.css'
import {
  isUnanswered,
  mayBeImportedText,
  NOTHING_TO_IMPORT,
  previewEndOf,
  rejectedRowsOf,
  useConfirmOrderImport,
  useDiscardOrderImport,
  useImportCallPending,
  useImportCallSent,
  type OrderImportOutcome,
  type OrderImportPreview,
  type PreviewEnd,
  type RejectedImportRow,
} from './orderImport.ts'

/** The status of a confirmation a rule refused, which the core checks after the version (BR-76). */
const UNPROCESSABLE_CONTENT = 422

/**
 * A failure the screen shows beside the button: one that leaves the preview as it was, such as a
 * lost connection. A refusal that ends the preview, or one that lists rows, the screen shows itself.
 */
function shownFailure(error: Error | null): RequestFailure | undefined {
  if (!(error instanceof RequestError) || previewEndOf(error.failure) !== undefined) {
    return undefined
  }
  const { failure } = error
  return failure.kind === 'refused' && failure.problem.code === NOTHING_TO_IMPORT
    ? undefined
    : failure
}

/** What confirming does with the preview on screen, and what the screen does with its answer. */
export interface ConfirmImportProps {
  readonly preview: OrderImportPreview
  /** The preview's `ETag`, as the upload or the read answered it. */
  readonly etag: string
  /** The uploaded file's name, which the hint names, so the file confirmed is never in doubt. */
  readonly fileName: string
  /**
   * Whether a confirmation already answered that no row is valid now (FR-413). The button then
   * waits for a new upload or a discard, as #231 asks, though a later confirmation could find a row
   * valid again, such as once a colleague moves an order off a full date.
   */
  readonly hasNothingToImport: boolean
  /** Called with the confirmation's answer, the counts and rows that count (ADR-172). */
  readonly onConfirmed: (outcome: OrderImportOutcome) => void
  /** Called when no row is valid now, with each row by its number and reasons; the preview stays. */
  readonly onNothingToImport: (rejected: RejectedImportRow[]) => void
  /** Called when the preview has ended, and can be neither confirmed nor discarded. */
  readonly onEnded: (end: PreviewEnd) => void
  /** Called when no answer of the core's came, so the import may be stored: only the core knows. */
  readonly onUnanswered: () => void
  /**
   * Called when a rule refused it and the preview stays: the core compares the version before any
   * rule, so no earlier confirmation was stored either.
   */
  readonly onRefused: () => void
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
 * and never while a discard or an upload is on its way. A failure that neither ends the preview nor
 * lists rows shows here, told as a read's failure is, so it offers Try again after any failure but
 * a refusal. That is safe: a confirmation that was stored moved the version, so a second one is
 * refused, and the screen then reads the import again to say what became of it. While one may be
 * stored, the failure says so.
 */
export function ConfirmImport({
  preview,
  etag,
  fileName,
  hasNothingToImport,
  onConfirmed,
  onNothingToImport,
  onEnded,
  onUnanswered,
  onRefused,
  isOutcomeUnknown,
  mayBeImported,
}: ConfirmImportProps) {
  const { t } = useTranslation('orders')
  const confirm = useConfirmOrderImport()
  const callPending = useImportCallPending()
  const hintId = useId()
  const failure = isOutcomeUnknown ? undefined : shownFailure(confirm.error)
  const shouldImport = preview.rows.length - preview.rejectedRows
  const failureShown = useRef<HTMLDivElement>(null)
  const callSent = useImportCallSent()

  useEffect(() => {
    if (failure !== undefined) {
      failureShown.current?.focus()
    }
  }, [failure])

  const send = () => {
    if (callSent()) {
      return
    }
    confirm.mutate(
      { importId: preview.importId, etag },
      {
        onSuccess: onConfirmed,
        onError: (error) => {
          if (!(error instanceof RequestError)) {
            return
          }
          const end = previewEndOf(error.failure)
          if (end !== undefined) {
            onEnded(end)
          } else if (
            error.failure.kind === 'refused' &&
            error.failure.problem.code === NOTHING_TO_IMPORT
          ) {
            onNothingToImport(rejectedRowsOf(error.failure.problem))
          } else if (isUnanswered(error.failure)) {
            onUnanswered()
          } else if (
            error.failure.kind === 'refused' &&
            error.failure.problem.status === UNPROCESSABLE_CONTENT
          ) {
            onRefused()
          }
        },
      },
    )
  }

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
        onClick={send}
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
          onRetry={send}
        />
      )}
    </Stack>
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
 * *Keep it* hands it back to *Discard* (NFR-46). A failure that leaves the preview as it was shows
 * under the question, with Try again.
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
  const failure = shownFailure(discard.error)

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

  const send = () => {
    if (callSent()) {
      return
    }
    discard.mutate(
      { importId, etag },
      {
        onSuccess: onDiscarded,
        onError: (error) => {
          const end = error instanceof RequestError ? previewEndOf(error.failure) : undefined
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
            onClick={send}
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
          <ProblemMessage ref={failureShown} operation="read" failure={failure} onRetry={send} />
        )}
      </Stack>
    </Alert>
  )
}
