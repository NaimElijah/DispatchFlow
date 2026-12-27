import { Alert, Button, Group, Stack, Text } from '@mantine/core'
import { useEffect, useId, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { ProblemMessage } from '../../../components/ProblemMessage.tsx'
import { RequestError, type RequestFailure } from '../../../lib/problems.ts'
import classes from './ImportScreen.module.css'
import {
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
  /**
   * Whether a confirmation already answered that no row is valid now (FR-413): another would only
   * answer the same until the file is fixed, so the button waits for a new upload.
   */
  readonly nothingToImport: boolean
  /** Called with the confirmation's answer, the counts and rows that count (ADR-172). */
  readonly onConfirmed: (outcome: OrderImportOutcome) => void
  /** Called when no row is valid now, with each row by its number and reasons; the preview stays. */
  readonly onNothingToImport: (rejected: RejectedImportRow[]) => void
  /** Called when the preview has ended, and can be neither confirmed nor discarded. */
  readonly onEnded: (end: PreviewEnd) => void
}

/**
 * *Confirm import*, the side column's main action (FR-204, ADR-086, ADR-172), with how many rows it
 * should import and how many it leaves out, by the preview's check. It is disabled, with why, only
 * when every row is rejected, or a confirmation found none valid: the core still checks (ADR-172
 * decision 1). It sends the preview's version as `If-Match` (BR-76), and never while a discard
 * or an upload is on its way. A failure that neither ends the preview nor lists rows shows here, told
 * as a read's failure is, so it offers Try again whatever failed. That is safe: a confirmation that
 * was stored moved the version, so a second one is refused, and the screen then reads the import
 * again to say what became of it.
 */
export function ConfirmImport({
  preview,
  etag,
  nothingToImport,
  onConfirmed,
  onNothingToImport,
  onEnded,
}: ConfirmImportProps) {
  const { t } = useTranslation('orders')
  const confirm = useConfirmOrderImport()
  const callPending = useImportCallPending()
  const hintId = useId()
  const failure = shownFailure(confirm.error)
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
          }
        },
      },
    )
  }

  const hint =
    shouldImport === 0
      ? t('importScreen.confirm.noneToImport')
      : nothingToImport
        ? t('importScreen.confirm.nothingNow')
        : [
            t('importScreen.confirm.shouldImport', { count: shouldImport }),
            preview.rejectedRows > 0 &&
              t('importScreen.confirm.leavesOut', { count: preview.rejectedRows }),
          ]
            .filter(Boolean)
            .join(' ')

  return (
    <Stack gap="xs">
      <Button
        fullWidth
        size="md"
        onClick={send}
        disabled={shouldImport === 0 || nothingToImport || (callPending && !confirm.isPending)}
        loading={confirm.isPending}
        aria-describedby={hintId}
      >
        {t('importScreen.confirm.button')}
      </Button>
      <Text id={hintId} size="sm" className={classes.hint}>
        {hint}
      </Text>
      {failure !== undefined && (
        <ProblemMessage ref={failureShown} operation="read" failure={failure} onRetry={send} />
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
 * *Discard*, beside the upload button (FR-399, NFR-31): it asks first, in place rather than in a
 * modal, whose scroll lock would write a `<style>` element (ADR-143), then sends
 * `discardOrderImport` with the preview's version (BR-76). The question takes the focus, and
 * *Keep it* hands it back to *Discard* (NFR-46). A failure that leaves the preview as it was shows
 * under the question, with Try again.
 */
export function DiscardImport({ importId, etag, onDiscarded, onEnded }: DiscardImportProps) {
  const { t } = useTranslation('orders')
  const discard = useDiscardOrderImport()
  const callPending = useImportCallPending()
  const [asking, setAsking] = useState(false)
  const question = useRef<HTMLDivElement>(null)
  const discardButton = useRef<HTMLButtonElement>(null)
  const returnFocus = useRef(false)
  const failureShown = useRef<HTMLDivElement>(null)
  const callSent = useImportCallSent()
  const failure = shownFailure(discard.error)

  useEffect(() => {
    if (asking) {
      question.current?.focus()
    } else if (returnFocus.current) {
      returnFocus.current = false
      discardButton.current?.focus()
    }
  }, [asking])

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

  if (!asking) {
    return (
      <Button
        ref={discardButton}
        variant="default"
        onClick={() => setAsking(true)}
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
              setAsking(false)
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
