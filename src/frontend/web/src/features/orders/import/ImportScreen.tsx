import { formatInstantDateTime } from '@dispatchflow/formatters'
import { Alert, Group, Loader, Stack, Text, VisuallyHidden } from '@mantine/core'
import { useQueryClient } from '@tanstack/react-query'
import { useEffect, useId, useMemo, useRef, useState, type Ref } from 'react'
import { useTranslation } from 'react-i18next'
import { Card } from '../../../components/Card.tsx'
import { PageHeader } from '../../../components/PageHeader.tsx'
import { ProblemMessage } from '../../../components/ProblemMessage.tsx'
import { usePageTitle } from '../../../components/usePageTitle.ts'
import { RequestError } from '../../../lib/problems.ts'
import { problemText } from '../../../lib/problemText.ts'
import { ConfirmImport, DiscardImport } from './ConfirmStep.tsx'
import classes from './ImportScreen.module.css'
import {
  mayBeImportedText,
  ORDER_IMPORTS_KEY,
  orderImportKey,
  previewEndOf,
  rowsWithReasons,
  useImportCallPending,
  useOrderImport,
  type OrderImportOutcome,
  type OrderImportPreview,
  type OrderImportRow,
  type PreviewEnd,
  type RejectedImportRow,
} from './orderImport.ts'
import { PreviewTable } from './PreviewTable.tsx'
import { RowErrors } from './RowErrors.tsx'
import { UploadStep } from './UploadStep.tsx'
import { useFileUpload } from './useFileUpload.ts'
import { useMinutesLeft } from './useMinutesLeft.ts'

/**
 * How many rejected rows the card lists with their reasons before it points at the table, which
 * lists them all with theirs: a file of last week's orders rejects every row, and would push the
 * table four screens down.
 */
const LISTED_IN_SUMMARY = 5

/** How long the core keeps a preview: one hour (FR-399). */
const PREVIEW_LIFETIME_MS = 60 * 60_000

/** The import's three steps, in order. */
const STEPS = ['upload', 'check', 'confirm'] as const

/** The step in progress, or `finished` once the import is confirmed and every step is done. */
type Step = (typeof STEPS)[number] | 'finished'

/** The steps as the picture shows them: the ones done ticked, the current one in the accent. */
function ImportSteps({ current }: { readonly current: Step }) {
  const { t } = useTranslation('orders')
  const currentIndex = current === 'finished' ? STEPS.length : STEPS.indexOf(current)
  return (
    <ol className={classes.steps} aria-label={t('importScreen.steps.label')}>
      {STEPS.map((step, index) => {
        const state = index < currentIndex ? 'done' : index === currentIndex ? 'current' : 'next'
        return (
          <li
            key={step}
            className={classes.step}
            data-state={state}
            aria-current={state === 'current' ? 'step' : undefined}
          >
            <span className={classes.stepMark} aria-hidden>
              {state === 'done' ? '✓' : index + 1}
            </span>
            {t(`importScreen.steps.${step}`)}
            {state === 'done' && <VisuallyHidden>{t('importScreen.steps.done')}</VisuallyHidden>}
            {state === 'current' && (
              <VisuallyHidden>{t('importScreen.steps.current')}</VisuallyHidden>
            )}
          </li>
        )
      })}
    </ol>
  )
}

/**
 * The first rejected rows, each by its number with its reasons and what to fix (FR-204, FR-312,
 * NFR-144), then how many more the table lists.
 */
function RejectedRowsList({ rows }: { readonly rows: readonly OrderImportRow[] }) {
  const { t } = useTranslation('orders')
  const rejected = rows.filter((row) => row.errors.length > 0)
  const unlisted = rejected.length - LISTED_IN_SUMMARY
  return (
    <>
      <ul className={classes.rejectedRows}>
        {rejected.slice(0, LISTED_IN_SUMMARY).map((row) => (
          <li key={row.row}>
            <strong>{t('importScreen.summary.row', { row: row.row })}</strong>
            <RowErrors errors={row.errors} />
          </li>
        ))}
      </ul>
      {unlisted > 0 && (
        <Text size="sm" className={classes.more}>
          {t('importScreen.summary.more', { count: unlisted })}
        </Text>
      )}
    </>
  )
}

/**
 * How many rows the preview's check rejected and how many should import, and the first rejected
 * rows by their number with their reasons and what to fix (FR-204, FR-312, NFR-144); the table
 * lists every one. The count is the preview's and no promise: confirming checks every row again
 * (ADR-172 decision 2). With every row rejected there is nothing to confirm (FR-413). It sends the
 * dispatcher to each row's own words, since not every row can be fixed in the file: one whose
 * address several customers share is added in *New order*. Its heading takes the focus when a new
 * preview arrives (NFR-46). While its valid rows may be in already, it doesn't say to upload the
 * whole file again (ADR-172).
 */
function PreviewSummary({
  preview,
  mayBeImported,
  headingRef,
}: {
  readonly preview: OrderImportPreview
  readonly mayBeImported: boolean
  readonly headingRef: Ref<HTMLHeadingElement>
}) {
  const { t } = useTranslation('orders')
  const headingId = useId()
  const shouldImport = preview.rows.length - preview.rejectedRows
  const shouldImportText = t('importScreen.summary.shouldImport', { count: shouldImport })

  if (preview.rejectedRows === 0) {
    return (
      <Card tone="good" aria-labelledby={headingId}>
        <h2
          id={headingId}
          ref={headingRef}
          tabIndex={-1}
          className={classes.summaryHeading}
          data-tone="good"
        >
          {t('importScreen.summary.clean')}
        </h2>
        <Text size="sm">{shouldImportText}</Text>
      </Card>
    )
  }
  return (
    <Card tone="refused" aria-labelledby={headingId}>
      <h2
        id={headingId}
        ref={headingRef}
        tabIndex={-1}
        className={classes.summaryHeading}
        data-tone="refused"
      >
        {t('importScreen.summary.rejected', { count: preview.rejectedRows })}
      </h2>
      <Text size="sm">
        {shouldImport === 0
          ? t('importScreen.summary.noneToImport')
          : mayBeImported
            ? shouldImportText
            : `${t('importScreen.summary.leftOut')} ${shouldImportText}`}
      </Text>
      <RejectedRowsList rows={preview.rows} />
    </Card>
  )
}

/**
 * What the confirmation did, from its own answer, never the preview's, since it checked every row
 * again (ADR-172 decision 2): how many orders it imported and new customers it created, in the good
 * tint, with why a new customer's orders wait for its location (FR-311, BR-14); then, in the refused
 * tint, the rows it left out with their reasons (FR-204, FR-414). Its heading takes the focus.
 */
function ConfirmedResult({
  outcome,
  rows,
  headingRef,
}: {
  readonly outcome: OrderImportOutcome
  readonly rows: readonly OrderImportRow[]
  readonly headingRef: Ref<HTMLHeadingElement>
}) {
  const { t } = useTranslation('orders')
  const importedId = useId()
  const leftOutId = useId()
  const newCustomers = outcome.newCustomers.length
  return (
    <>
      <Card tone="good" aria-labelledby={importedId}>
        <h2
          id={importedId}
          ref={headingRef}
          tabIndex={-1}
          className={classes.summaryHeading}
          data-tone="good"
        >
          {t('importScreen.result.imported', { count: outcome.orders.length })}
        </h2>
        {newCustomers > 0 && (
          <Text size="sm">
            {t('importScreen.result.newCustomers', { count: newCustomers })}{' '}
            {t('importScreen.result.newCustomersLocation')}
          </Text>
        )}
      </Card>
      {outcome.rejected.length > 0 && (
        <Card tone="refused" aria-labelledby={leftOutId}>
          <h2 id={leftOutId} className={classes.summaryHeading} data-tone="refused">
            {t('importScreen.result.leftOut', { count: outcome.rejected.length })}
          </h2>
          <Text size="sm">{t('importScreen.result.leftOutNextStep')}</Text>
          <RejectedRowsList rows={rows} />
        </Card>
      )}
    </>
  )
}

/**
 * A confirmation that found no row valid now, so imported nothing (FR-413): customers, references
 * or dates may have changed since the preview. The preview stays, to be discarded or replaced, and
 * each row is listed with the confirmation's reasons. Its heading takes the focus.
 */
function NothingImported({
  rows,
  headingRef,
}: {
  readonly rows: readonly OrderImportRow[]
  readonly headingRef: Ref<HTMLHeadingElement>
}) {
  const { t } = useTranslation('orders')
  const headingId = useId()
  return (
    <Card tone="refused" aria-labelledby={headingId}>
      <h2
        id={headingId}
        ref={headingRef}
        tabIndex={-1}
        className={classes.summaryHeading}
        data-tone="refused"
      >
        {t('importScreen.nothingToImport.heading')}
      </h2>
      <Text size="sm">{t('importScreen.nothingToImport.text')}</Text>
      <RejectedRowsList rows={rows} />
    </Card>
  )
}

/** The code each ending has its words under in `problems`; the others are the screen's own. */
const END_CODES = {
  alreadyConfirmed: 'IMPORT_ALREADY_CONFIRMED',
  discarded: 'IMPORT_DISCARDED',
  expired: 'IMPORT_EXPIRED',
} as const

/**
 * Why the preview is gone, and what to do next (FR-399, NFR-144): discarded here, in the good
 * colour, or ended otherwise, which the upload step under it offers to start again. It counts the
 * rows an import found confirmed left out, but never lists them: their own card may start below the
 * window's edge, and many of them would push the upload step past it. It takes the focus, so a
 * screen reader hears it (NFR-46).
 */
function EndedMessage({ end, leftOut }: { readonly end: Ended; readonly leftOut: number }) {
  const { t } = useTranslation('orders')
  const { t: tProblems } = useTranslation('problems')
  const message = useRef<HTMLDivElement>(null)

  useEffect(() => {
    message.current?.focus()
  }, [end])

  const { text, nextStep } =
    end === 'discardedHere'
      ? { text: t('importScreen.discard.done'), nextStep: t('importScreen.discard.doneNextStep') }
      : end === 'gone'
        ? {
            text: t('importScreen.ended.gone.text'),
            nextStep: t('importScreen.ended.gone.nextStep'),
          }
        : problemText(tProblems, END_CODES[end])
  return (
    <Alert
      ref={message}
      tabIndex={-1}
      color={end === 'discardedHere' ? 'green' : 'red'}
      title={text}
    >
      {leftOut > 0 && (
        <Text size="sm" fw={600}>
          {t('importScreen.ended.leftOut', { count: leftOut })}
        </Text>
      )}
      <Text size="sm">{nextStep}</Text>
    </Alert>
  )
}

/**
 * Every row an import found confirmed when the core was asked left out, by its number with its
 * reasons and the customers they name, and what to do with them (FR-414, NFR-144). The table's rows
 * are gone with the preview, so it lists them all, in a card of its own under the upload step: many
 * of them would push that step far down the page.
 */
function LeftOutAfterAll({ rows }: { readonly rows: readonly OrderImportRow[] }) {
  const { t } = useTranslation('orders')
  const headingId = useId()
  return (
    <Card tone="refused" aria-labelledby={headingId}>
      <h2 id={headingId} className={classes.summaryHeading} data-tone="refused">
        {t('importScreen.result.leftOut', { count: rows.length })}
      </h2>
      <Text size="sm">{t('importScreen.result.leftOutNextStep')}</Text>
      <ul className={classes.rejectedRows}>
        {rows.map(({ row, errors }) => (
          <li key={row}>
            <strong>{t('importScreen.summary.row', { row })}</strong>
            <RowErrors errors={errors} />
          </li>
        ))}
      </ul>
    </Card>
  )
}

/** Says that the core is being asked what became of the preview, for as long as it is (NFR-46). */
function AskingStatus() {
  const { t } = useTranslation('orders')
  return (
    <Group gap="xs" role="status">
      <Loader size="xs" />
      <Text size="sm">{t('importScreen.ended.asking')}</Text>
    </Group>
  )
}

/**
 * The minutes left to confirm a preview (FR-399). Once none is left, the screen asks the core what
 * became of it, which ends it; after a confirmation the core never answered, only Try again asks.
 */
function TimeLeft({ onExpired }: { readonly onExpired: (() => void) | undefined }) {
  const { t } = useTranslation('orders')
  // It first shows as the preview arrives, so the hour starts here. `expiresAt` is on the core's
  // clock, and a computer an hour ahead of it would end every preview as it arrives.
  const [endsAtMs] = useState(() => Date.now() + PREVIEW_LIFETIME_MS)
  const minutesLeft = useMinutesLeft(endsAtMs, onExpired)
  return (
    <Text size="sm" className={classes.expires}>
      {t('importScreen.file.minutesLeft', { count: minutesLeft })}
    </Text>
  )
}

/**
 * The file's name and figures beside the rows: the preview's counts, when it expires and the
 * minutes left, or, once confirmed, the confirmation's own counts (ADR-172 decision 2). While its
 * orders may be in already, only the minutes left show: the rest says to upload the file again.
 */
function FileFigures({
  fileName,
  preview,
  rows,
  outcome,
  mayBeImported,
  onExpired,
}: {
  readonly fileName: string
  readonly preview: OrderImportPreview
  /** The rows as they show: with the preview's reasons, or a refused confirmation's. */
  readonly rows: readonly OrderImportRow[]
  readonly outcome: OrderImportOutcome | undefined
  readonly mayBeImported: boolean
  /** Called at most once, when the hour is over; while it is `undefined`, the call is held. */
  readonly onExpired: (() => void) | undefined
}) {
  const { t } = useTranslation('orders')
  const headingId = useId()
  const rejectedRows = rows.filter((row) => row.errors.length > 0).length
  const figures =
    outcome === undefined
      ? ([
          { label: t('importScreen.file.rows'), value: preview.rows.length, tone: 'plain' },
          {
            label: t('importScreen.file.shouldImport'),
            value: rows.length - rejectedRows,
            tone: 'good',
          },
          { label: t('importScreen.file.rejected'), value: rejectedRows, tone: 'refused' },
        ] as const)
      : ([
          { label: t('importScreen.file.rows'), value: preview.rows.length, tone: 'plain' },
          { label: t('importScreen.file.imported'), value: outcome.orders.length, tone: 'good' },
          {
            label: t('importScreen.file.leftOut'),
            value: outcome.rejected.length,
            tone: 'refused',
          },
          {
            label: t('importScreen.file.newCustomers'),
            value: outcome.newCustomers.length,
            tone: 'plain',
          },
        ] as const)
  return (
    <Card aria-labelledby={headingId}>
      <h2 id={headingId} className={classes.fileName}>
        <bdi>{fileName}</bdi>
      </h2>
      <dl className={classes.figures} aria-label={t('importScreen.file.counts')}>
        {figures.map(({ label, value, tone }) => (
          <div key={label} className={classes.figure}>
            <dt>{label}</dt>
            {/* A zero is neither good nor bad news: no rejected row is not a refusal. */}
            <dd data-tone={value === 0 ? 'plain' : tone}>{value}</dd>
          </div>
        ))}
      </dl>
      {outcome === undefined && (
        <>
          {!mayBeImported && (
            <Text size="sm" className={classes.expires}>
              {t('importScreen.file.expires', {
                time: formatInstantDateTime(new Date(preview.expiresAt)),
              })}
            </Text>
          )}
          <TimeLeft key={preview.importId} onExpired={onExpired} />
        </>
      )}
    </Card>
  )
}

/** The file that was uploaded last: its import's ID and its name, which the core doesn't keep. */
interface Uploaded {
  readonly importId: string
  readonly fileName: string
}

/**
 * What a confirmation answered for the preview on screen, or that the core never answered it. An
 * unanswered one stays so, even when the core turns out to hold a preview still, since it may be
 * working on it, until a later one is answered (`confirmed`, `nothingToImport`) or refused by a rule,
 * the preview ends, or another file is uploaded. A later `TRY_AGAIN_LATER` leaves it: the lock that
 * one waited for may be the first one's.
 */
type Decision =
  | { readonly kind: 'confirmed'; readonly importId: string; readonly outcome: OrderImportOutcome }
  | {
      readonly kind: 'nothingToImport'
      readonly importId: string
      readonly rejected: readonly RejectedImportRow[]
    }
  | { readonly kind: 'unanswered'; readonly importId: string }

/** Why no preview shows any more: discarded on this screen, or ended otherwise. */
type Ended = Exclude<PreviewEnd, 'stale'> | 'discardedHere'

/**
 * The import screen (FR-10, FR-203, FR-204, FR-399, ADR-086, ADR-172), as `docs/design/import.png`
 * draws it: a dispatcher uploads an orders file, sees how many rows should import and how many are
 * rejected, each rejected row with its reasons, and every row in a table, then confirms the preview,
 * which imports every row valid now, or discards it. A file the core can't read shows why.
 *
 * The preview and its `ETag` stay in the query cache, in memory only (NFR-230), for confirming or
 * discarding it; leaving the screen drops them. A confirmation's answer replaces the preview's
 * counts and reasons, since it checked every row again; one that found no row valid keeps the
 * preview (FR-413). A preview that ends, by its hour, a discard, or another tab, returns the upload
 * step with why, and with the file chosen last, or why it was refused. As the hour ends the core is
 * asked, but not after a confirmation it never answered: only Try again asks then. The page's title
 * and path hold no file name, which may name a customer (ADR-076).
 *
 * Once an import is in, a file chosen or sent before it is forgotten, with its Try again: it is
 * often the same file, fixed, and would add every order without a reference twice (ADR-172).
 */
export function ImportScreen() {
  const { t } = useTranslation('orders')
  const { t: tShell } = useTranslation('shell')
  const title = t('importScreen.title')
  usePageTitle(title)
  const [uploaded, setUploaded] = useState<Uploaded>()
  const [decision, setDecision] = useState<Decision>()
  const [ended, setEnded] = useState<Ended>()
  // The rows a confirmation found by reading the import again left out, which its answer, lost,
  // would have listed.
  const [endedLeftOut, setEndedLeftOut] = useState<readonly OrderImportRow[]>([])
  const read = useOrderImport(uploaded?.importId)
  const preview = read.data?.data?.kind === 'PREVIEWED' ? read.data.data : undefined
  const etag = read.data?.etag ?? undefined
  const queryClient = useQueryClient()
  const resultHeading = useRef<HTMLHeadingElement>(null)
  const readFailureShown = useRef<HTMLDivElement>(null)
  const callPending = useImportCallPending()
  // A read refused as NOT_FOUND is a preview its sweep deleted, said as an ending.
  const readEnd = read.error instanceof RequestError ? previewEndOf(read.error.failure) : undefined
  const end = ended ?? (readEnd === 'stale' ? undefined : readEnd)
  const shown = end === undefined ? preview : undefined
  const ofShown =
    shown !== undefined && decision?.importId === shown.importId ? decision : undefined
  const isUnanswered = ofShown?.kind === 'unanswered'
  const decided = ofShown?.kind === 'unanswered' ? undefined : ofShown
  const confirmed = decided?.kind === 'confirmed' ? decided.outcome : undefined
  const rows = useMemo(
    () =>
      shown === undefined || decided === undefined
        ? shown?.rows
        : rowsWithReasons(
            shown.rows,
            decided.kind === 'confirmed' ? decided.outcome.rejected : decided.rejected,
          ),
    [shown, decided],
  )
  const isOutcomeUnknown = read.isFetching || read.error !== null
  const mayBeImported = isOutcomeUnknown || isUnanswered
  // As the hour ends, a call on its way may have been in time: its own answer says so. A confirmation
  // that got none may still be running, and until it is stored the core would say the preview is
  // gone. So nothing asks by itself after one: the screen offers Try again.
  const mustWaitToAsk = callPending || isUnanswered
  const shownStage = shown === undefined ? undefined : `${shown.importId}:${decided?.kind ?? ''}`

  useEffect(() => {
    if (shownStage !== undefined) {
      resultHeading.current?.focus()
    }
  }, [shownStage])

  useEffect(() => {
    if (read.error !== null) {
      readFailureShown.current?.focus()
    }
  }, [read.error])

  // The rows are personal data: none stays in memory once the screen is left (NFR-230).
  useEffect(() => () => queryClient.removeQueries({ queryKey: ORDER_IMPORTS_KEY }), [queryClient])

  const onUploaded = (importId: string, fileName: string) => {
    if (uploaded !== undefined && uploaded.importId !== importId) {
      queryClient.removeQueries({ queryKey: orderImportKey(uploaded.importId) })
    }
    setUploaded({ importId, fileName })
    setDecision(undefined)
    setEnded(undefined)
    setEndedLeftOut([])
  }
  const upload = useFileUpload(onUploaded)

  /**
   * The preview can be neither confirmed nor discarded any more: it leaves the cache.
   *
   * @param leftOut the rows a confirmation found by reading the import left out, none otherwise
   */
  const onEnded = (why: Ended, leftOut: readonly OrderImportRow[] = []) => {
    if (uploaded !== undefined) {
      queryClient.removeQueries({ queryKey: orderImportKey(uploaded.importId) })
    }
    if (why === 'alreadyConfirmed') {
      upload.choose(null)
    }
    setUploaded(undefined)
    setDecision(undefined)
    setEnded(why)
    setEndedLeftOut(leftOut)
  }

  /**
   * Asks the core what became of the preview. After a moved version, an answer that was lost or the
   * hour's end, only the core knows whether the import was confirmed, and importing its file again
   * could add every order without a reference twice (ADR-172).
   *
   * @param whyGone what to say when the core has no such preview any more
   */
  const readAgain = async (whyGone: 'gone' | 'expired' = 'gone') => {
    const { data, error } = await read.refetch()
    const why = error instanceof RequestError ? previewEndOf(error.failure) : undefined
    if (error === null && data?.data?.kind === 'CONFIRMED') {
      // The preview's rows, still at hand, name the customers of an address several share.
      const reasoned = rowsWithReasons(preview?.rows ?? [], data.data.rejected)
      onEnded(
        'alreadyConfirmed',
        reasoned.filter(({ errors }) => errors.length > 0),
      )
    } else if (why !== undefined && why !== 'stale') {
      onEnded(why === 'gone' ? whyGone : why)
    }
  }

  const onCallEnded = (why: PreviewEnd) => {
    if (why === 'stale') {
      void readAgain()
    } else {
      onEnded(why)
    }
  }

  const step = confirmed !== undefined ? 'finished' : shown === undefined ? 'upload' : 'check'
  const inProgress = uploaded !== undefined && end === undefined

  return (
    <Stack>
      <PageHeader title={title} path={[tShell('navigation.orders'), tShell('navigation.import')]} />
      <ImportSteps current={step} />
      <div className={classes.layout}>
        <div className={classes.main}>
          {end !== undefined && <EndedMessage end={end} leftOut={endedLeftOut.length} />}
          {!inProgress && (
            <Card>
              <UploadStep upload={upload} />
            </Card>
          )}
          {end === 'alreadyConfirmed' && endedLeftOut.length > 0 && (
            <LeftOutAfterAll rows={endedLeftOut} />
          )}
          {inProgress && read.error instanceof RequestError && (
            <>
              <ProblemMessage
                ref={readFailureShown}
                operation="read"
                failure={read.error.failure}
                warning={mayBeImportedText(t, read.error.failure)}
                onRetry={() => void readAgain()}
              />
              {read.isFetching && <AskingStatus />}
            </>
          )}
          {shown !== undefined && rows !== undefined && (
            <>
              {decided === undefined && (
                <PreviewSummary
                  preview={shown}
                  mayBeImported={mayBeImported}
                  headingRef={resultHeading}
                />
              )}
              {decided?.kind === 'confirmed' && (
                <ConfirmedResult outcome={decided.outcome} rows={rows} headingRef={resultHeading} />
              )}
              {decided?.kind === 'nothingToImport' && (
                <NothingImported rows={rows} headingRef={resultHeading} />
              )}
            </>
          )}
        </div>
        {inProgress && (
          <div className={classes.side}>
            {shown !== undefined && rows !== undefined && (
              <FileFigures
                fileName={uploaded.fileName}
                preview={shown}
                rows={rows}
                outcome={confirmed}
                mayBeImported={mayBeImported}
                onExpired={mustWaitToAsk ? undefined : () => void readAgain('expired')}
              />
            )}
            {shown !== undefined && etag !== undefined && confirmed === undefined && (
              <ConfirmImport
                key={shown.importId}
                preview={shown}
                etag={etag}
                fileName={uploaded.fileName}
                hasNothingToImport={decided?.kind === 'nothingToImport'}
                onConfirmed={(outcome) => {
                  upload.choose(null)
                  setDecision({ kind: 'confirmed', importId: shown.importId, outcome })
                }}
                onNothingToImport={(rejected) =>
                  setDecision({ kind: 'nothingToImport', importId: shown.importId, rejected })
                }
                onEnded={onCallEnded}
                onUnanswered={() => {
                  setDecision({ kind: 'unanswered', importId: shown.importId })
                  void readAgain()
                }}
                onRefused={() => setDecision(undefined)}
                isOutcomeUnknown={isOutcomeUnknown}
                mayBeImported={isUnanswered}
              />
            )}
            {read.isFetching && read.error === null && <AskingStatus />}
            <Card>
              <UploadStep
                upload={upload}
                replacing
                beside={
                  shown !== undefined &&
                  etag !== undefined &&
                  confirmed === undefined && (
                    <DiscardImport
                      key={shown.importId}
                      importId={shown.importId}
                      etag={etag}
                      onDiscarded={() => onEnded('discardedHere')}
                      onEnded={onCallEnded}
                    />
                  )
                }
              />
            </Card>
          </div>
        )}
        {shown !== undefined && rows !== undefined && (
          // After the side column, so that below the wide layout Confirm import comes before the
          // rows, which may be a thousand; the grid puts the table back under the summary.
          <div className={classes.rows}>
            <Card>
              <PreviewTable key={shownStage} rows={rows} isConfirmed={confirmed !== undefined} />
            </Card>
          </div>
        )}
      </div>
    </Stack>
  )
}
