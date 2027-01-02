import { formatInstantDateTime } from '@dispatchflow/formatters'
import { Alert, Stack, Text, VisuallyHidden } from '@mantine/core'
import { useQueryClient, type QueryClient } from '@tanstack/react-query'
import { useEffect, useId, useMemo, useRef, useState, type Ref } from 'react'
import { useTranslation } from 'react-i18next'
import { Card } from '../../../components/Card.tsx'
import { PageHeader } from '../../../components/PageHeader.tsx'
import { ProblemMessage } from '../../../components/ProblemMessage.tsx'
import { usePageTitle } from '../../../components/usePageTitle.ts'
import { RequestError, type RequestFailure } from '../../../lib/problems.ts'
import { problemText } from '../../../lib/problemText.ts'
import { AskingStatus, AwaitedConfirmation } from './AwaitedConfirmation.tsx'
import {
  ConfirmImport,
  DiscardImport,
  LostConfirmation,
  type ConfirmationHandlers,
} from './ConfirmStep.tsx'
import classes from './ImportScreen.module.css'
import {
  explainFailedConfirmation,
  mayBeImportedText,
  toFailureWithTryAgain,
  ORDER_IMPORTS_KEY,
  orderImportKey,
  findPreviewEndReason,
  rowsWithReasons,
  useConfirmationPending,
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
import {
  forgetSeenConfirmations,
  hasUnansweredConfirmation,
  useConfirmationWhileAway,
  type EndedConfirmation,
} from './unseenConfirmation.ts'
import { UploadStep } from './UploadStep.tsx'
import { useFileUpload } from './useFileUpload.ts'
import { useMinutesLeft } from './useMinutesLeft.ts'

/**
 * How many rejected rows the card lists with their reasons before it points at the table, which
 * lists them all with theirs: a file of last week's orders rejects every row, and would push the
 * table four screens down.
 */
const LISTED_IN_SUMMARY = 5

/** How long a preview can be confirmed: one hour from its upload (FR-399). */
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
function RejectedRowsList({
  rows,
  hasTable = true,
}: {
  readonly rows: readonly OrderImportRow[]
  /** Whether a table lists them all under it; with none, every rejected row is listed here. */
  readonly hasTable?: boolean
}) {
  const { t } = useTranslation('orders')
  const rejected = rows.filter((row) => row.errors.length > 0)
  const listed = hasTable ? LISTED_IN_SUMMARY : rejected.length
  const unlisted = rejected.length - listed
  return (
    <>
      <ul className={classes.rejectedRows}>
        {rejected.slice(0, listed).map((row) => (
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
 * tint, the rows it left out with their reasons (FR-204, FR-414), all of them when no table lists
 * them. Its heading takes the focus.
 */
function ConfirmedResult({
  outcome,
  rows,
  hasTable,
  headingRef,
}: {
  readonly outcome: OrderImportOutcome
  readonly rows: readonly OrderImportRow[]
  /** Whether the preview's rows are at hand, for the table: they are gone once the screen is left. */
  readonly hasTable: boolean
  readonly headingRef: Ref<HTMLHeadingElement>
}) {
  const { t } = useTranslation('orders')
  const importedId = useId()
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
        <LeftOutRows count={outcome.rejected.length} rows={rows} hasTable={hasTable} />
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
  hasTable,
  headingRef,
}: {
  readonly rows: readonly OrderImportRow[]
  readonly hasTable: boolean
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
      <RejectedRowsList rows={rows} hasTable={hasTable} />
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
 * colour, or ended otherwise, in red. The upload step comes under it. It counts the rows that an
 * import found confirmed left out, since their card, under that step, may start below the window's
 * edge. It never lists them: many would push the step past that edge. It takes the focus, so a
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
 * The rows a confirmed import left out, by their numbers with their reasons and the customers they
 * name, where they are known, and what to do with them (FR-414, NFR-144): the first ones over a table
 * that lists them all, or, once the preview's rows are gone, every one. For an import found confirmed
 * when the core was asked, it comes under the upload step: many rows would push that step far down the
 * page.
 */
function LeftOutRows({
  count,
  rows,
  hasTable,
}: {
  readonly count: number
  readonly rows: readonly OrderImportRow[]
  readonly hasTable: boolean
}) {
  const { t } = useTranslation('orders')
  const headingId = useId()
  return (
    <Card tone="refused" aria-labelledby={headingId}>
      <h2 id={headingId} className={classes.summaryHeading} data-tone="refused">
        {t('importScreen.result.leftOut', { count })}
      </h2>
      <Text size="sm">{t('importScreen.result.leftOutNextStep')}</Text>
      <RejectedRowsList rows={rows} hasTable={hasTable} />
    </Card>
  )
}

/**
 * The minutes left to confirm a preview (FR-399). Once none is left and no other call is on its
 * way, the screen asks the core what became of the preview. After a confirmation that got no answer
 * it doesn't ask: only Try again does.
 */
function TimeLeft({
  endsAtMs,
  onExpired,
}: {
  readonly endsAtMs: number
  readonly onExpired: (() => void) | undefined
}) {
  const { t } = useTranslation('orders')
  const minutesLeft = useMinutesLeft(endsAtMs, onExpired)
  return (
    <Text size="sm" className={classes.expires}>
      {t('importScreen.file.minutesLeft', { count: minutesLeft })}
    </Text>
  )
}

/**
 * The file's name and figures beside the rows: the counts of the rows as they show, when the
 * preview expires and the minutes left, or, once confirmed, the confirmation's own counts (ADR-172
 * decision 2). While its orders may be in already, the time it expires is left out, since that text
 * says to upload the file again; the counts and the minutes left still show.
 */
function FileFigures({
  fileName,
  preview,
  rows,
  outcome,
  endsAtMs,
  mayBeImported,
  onExpired,
}: {
  readonly fileName: string
  readonly preview: OrderImportPreview
  /** The rows as they show: with the preview's reasons, or a confirmation's once it answered. */
  readonly rows: readonly OrderImportRow[]
  readonly outcome: OrderImportOutcome | undefined
  /** When the preview's hour ends, on the browser's own clock. */
  readonly endsAtMs: number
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
          <TimeLeft key={preview.importId} endsAtMs={endsAtMs} onExpired={onExpired} />
        </>
      )}
    </Card>
  )
}

/** The file that was uploaded last: its import's ID and its name, which the core doesn't keep. */
interface Uploaded {
  readonly importId: string
  /** `undefined` once the screen was left: a file's name may name a customer, so none is kept. */
  readonly fileName: string | undefined
  /**
   * When the preview's hour ends, counted from its arrival on the browser's own clock. `expiresAt` is
   * on the core's, and a computer an hour ahead of it would end every preview as it arrives.
   */
  readonly endsAtMs: number
  /**
   * The `ETag` sent with a confirmation whose end nobody had seen when the screen was left. One a
   * read answers wins over it.
   */
  readonly etag?: string
  /** How that confirmation failed, when it neither ended the preview nor found no row valid. */
  readonly failureWhileAway?: RequestFailure
}

/**
 * What a confirmation answered for the preview on screen, or that it got no answer. An unanswered
 * one stays so, even when the core turns out to hold a preview still, since it may be working on
 * it, until a later one is answered (`confirmed`, `nothingToImport`) or refused by a rule, until a
 * read after a later one's moved version shows a preview still, or until the preview ends. No other
 * file is uploaded until then. A later `TRY_AGAIN_LATER` leaves it: the lock that one waited for
 * may be the first one's.
 */
type Decision =
  | { readonly kind: 'confirmed'; readonly outcome: OrderImportOutcome }
  | {
      readonly kind: 'nothingToImport'
      readonly rejected: readonly RejectedImportRow[]
    }
  | {
      readonly kind: 'unanswered'
      /** How the confirmation failed. */
      readonly failure: RequestFailure
    }

/** Why no preview shows any more: discarded on this screen, or ended otherwise. */
type Ended = Exclude<PreviewEnd, 'stale'> | 'discardedHere'

/** What the screen opens with: nothing, or the confirmation it was left after. */
interface Opening {
  readonly uploaded?: Uploaded
  readonly decision?: Decision
  readonly ended?: Ended
}

/**
 * Returns what the screen opens with, from the confirmation it was left after, if any. An answer
 * that says what was imported, that no row was valid, or how the preview ended opens the screen on
 * that. After any other end, a moved version among them, the import is `uploaded` with no word of
 * the core's on what became of it, and the screen then asks.
 */
function buildOpeningState(queryClient: QueryClient, away: EndedConfirmation | undefined): Opening {
  if (away === undefined) {
    return {}
  }
  const uploaded: Uploaded = { ...away.sent, fileName: undefined }
  if (away.status === 'confirmed') {
    return { uploaded, decision: { kind: 'confirmed', outcome: away.outcome } }
  }
  const refusal = explainFailedConfirmation(away.error)
  if (refusal.kind === 'nothingToImport') {
    return { uploaded, decision: { kind: 'nothingToImport', rejected: refusal.rejected } }
  }
  if (refusal.kind === 'ended') {
    return refusal.why === 'stale' ? { uploaded } : { ended: refusal.why }
  }
  const failure: RequestFailure =
    away.error instanceof RequestError
      ? away.error.failure
      : { kind: 'unexpected', problem: undefined }
  return {
    uploaded: { ...uploaded, failureWhileAway: failure },
    decision: hasUnansweredConfirmation(queryClient) ? { kind: 'unanswered', failure } : undefined,
  }
}

/**
 * The import screen (FR-10, FR-203, FR-204, FR-399, ADR-086, ADR-172), as `docs/design/import.png`
 * draws it: a dispatcher uploads an orders file, sees how many rows should import and how many are
 * rejected, each rejected row with its reasons, and every row in a table, then confirms the preview,
 * which imports every row valid now, or discards it. A file the core can't read shows why.
 *
 * The preview and its `ETag` stay in the query cache, in memory only (NFR-230), for confirming or
 * discarding it; leaving the screen drops them, but for the `ETag` a confirmation was sent with. A
 * confirmation's answer replaces the preview's counts and reasons, since it checked every row again;
 * one that found no row valid keeps the preview (FR-413). A preview that ends, by its hour, a discard,
 * or another tab, returns the upload step with why, and, unless the import is in, with the file
 * chosen last, or why it was refused. As the hour ends the core is asked, but not after a
 * confirmation that got no answer: only Try again asks then. The page's title and path hold no file
 * name, which may name a customer (ADR-076).
 *
 * While the orders may be in already, no file can be uploaded: one chosen before, or whose upload
 * failed, is held. Once the import is in, it is forgotten, with its Try again: it is often the same
 * file, fixed, and would add every order without a reference twice (ADR-172).
 *
 * A confirmation whose end nobody has seen outlives the screen (`unseenConfirmation.ts`): as it opens
 * again, it waits for that one's answer if it is still on its way, with nothing else to press, then
 * shows it as if the dispatcher had stayed. The file's name is gone, and so are the preview's rows,
 * unless the core still holds the preview and the screen reads them again. Once an end was shown,
 * the next visit starts at the upload.
 */
export function ImportScreen() {
  const { t } = useTranslation('orders')
  const { t: tShell } = useTranslation('shell')
  const title = t('importScreen.title')
  usePageTitle(title)
  const away = useConfirmationWhileAway()
  return (
    <Stack>
      <PageHeader title={title} path={[tShell('navigation.orders'), tShell('navigation.import')]} />
      {away?.status === 'pending' ? (
        <>
          <ImportSteps current="confirm" />
          <AwaitedConfirmation />
        </>
      ) : (
        <ImportWork away={away} />
      )}
    </Stack>
  )
}

/**
 * The import screen's steps. They start at the upload or, for a dispatcher who left the screen
 * during a confirmation, at how that confirmation ended.
 */
function ImportWork({ away }: { readonly away: EndedConfirmation | undefined }) {
  const { t } = useTranslation('orders')
  const queryClient = useQueryClient()
  const [opening] = useState(() => buildOpeningState(queryClient, away))
  const [uploaded, setUploaded] = useState(opening.uploaded)
  const [decision, setDecision] = useState(opening.decision)
  const [ended, setEnded] = useState(opening.ended)
  // Whether the screen still shows the import it was left after, and so says it is about that one.
  const [isOfEarlierVisit, setIsOfEarlierVisit] = useState(away !== undefined)
  // The rows left out by an import that the screen learned was confirmed by reading it, not from a
  // confirmation's answer.
  const [endedLeftOut, setEndedLeftOut] = useState<readonly OrderImportRow[]>([])
  const isUnanswered = decision?.kind === 'unanswered'
  const decided = decision?.kind === 'unanswered' ? undefined : decision
  const read = useOrderImport(uploaded?.importId, { enabled: decided === undefined })
  const preview = read.data?.data?.kind === 'PREVIEWED' ? read.data.data : undefined
  const etag = read.data?.etag ?? uploaded?.etag
  const resultHeading = useRef<HTMLHeadingElement>(null)
  const readFailureShown = useRef<HTMLDivElement>(null)
  const callPending = useImportCallPending()
  const isConfirming = useConfirmationPending()
  const confirmed = decided?.kind === 'confirmed' ? decided.outcome : undefined
  // A confirmation's own answer wins over a read that failed before it.
  const readError = confirmed === undefined ? read.error : null
  // A read refused as NOT_FOUND is a preview discarded or past its hour, said as an ending.
  const readEnd =
    readError instanceof RequestError ? findPreviewEndReason(readError.failure) : undefined
  // Past the hour the core calls a preview gone even while a confirmation that was in time is being
  // stored, so after one that got no answer, such a read ends nothing.
  const isGoneUnproven = isUnanswered && readEnd !== undefined && readEnd !== 'stale'
  // The rows a confirmed import left out, by number and reasons alone, when a read says it is
  // confirmed.
  const foundLeftOut = useMemo(
    () =>
      read.data?.data?.kind === 'CONFIRMED'
        ? rowsWithReasons([], read.data.data.rejected)
        : undefined,
    [read.data],
  )
  const end =
    ended ??
    (foundLeftOut !== undefined
      ? 'alreadyConfirmed'
      : isGoneUnproven || readEnd === 'stale'
        ? undefined
        : readEnd)
  const leftOutAfterAll = foundLeftOut ?? endedLeftOut
  const shown = end === undefined ? preview : undefined
  const rows = useMemo(
    () =>
      decided === undefined
        ? shown?.rows
        : rowsWithReasons(
            shown?.rows ?? [],
            decided.kind === 'confirmed' ? decided.outcome.rejected : decided.rejected,
          ),
    [shown, decided],
  )
  const isOutcomeUnknown = read.isFetching || readError !== null
  const mayBeImported = isOutcomeUnknown || isUnanswered
  // As the hour ends, a call on its way may have been in time: its own answer says so. A confirmation
  // that got none may still be running, and until it is stored the core would say the preview is
  // gone. So the hour's end asks nothing after one: the screen offers Try again.
  const mustWaitToAsk = callPending || isUnanswered
  const inProgress = uploaded !== undefined && end === undefined
  const shownStage =
    inProgress && rows !== undefined ? `${uploaded.importId}:${decided?.kind ?? ''}` : undefined
  // Back on a preview whose confirmation failed, that failure is the news, and takes the focus itself.
  const isFailureTheNews = decided === undefined && uploaded?.failureWhileAway !== undefined
  // With no rows, neither the preview's nor an answer's, the core is still to say what became of it.
  const isAsking = inProgress && rows === undefined && readError === null
  const isEndShown = end !== undefined || decided !== undefined
  // With no rows there is no Discard, so asking again is the only way on, even after a refusal.
  const readFailure =
    readError instanceof RequestError
      ? rows === undefined
        ? toFailureWithTryAgain(readError.failure)
        : readError.failure
      : undefined

  useEffect(() => {
    if (shownStage !== undefined && !isFailureTheNews) {
      resultHeading.current?.focus()
    }
  }, [shownStage, isFailureTheNews])

  useEffect(() => {
    if (isEndShown) {
      forgetSeenConfirmations(queryClient)
    }
  }, [isEndShown, queryClient])

  useEffect(() => {
    if (readError !== null) {
      readFailureShown.current?.focus()
    }
  }, [readError])

  // The rows are personal data: none stays in memory once the screen is left (NFR-230).
  useEffect(() => () => queryClient.removeQueries({ queryKey: ORDER_IMPORTS_KEY }), [queryClient])

  const onUploaded = (importId: string, fileName: string) => {
    if (uploaded !== undefined && uploaded.importId !== importId) {
      queryClient.removeQueries({ queryKey: orderImportKey(uploaded.importId) })
    }
    setUploaded({ importId, fileName, endsAtMs: Date.now() + PREVIEW_LIFETIME_MS })
    setDecision(undefined)
    setEnded(undefined)
    setEndedLeftOut([])
    setIsOfEarlierVisit(false)
  }
  const upload = useFileUpload(onUploaded)

  /**
   * Forgets the file chosen or sent before the import was in. It is often the same file, fixed, and
   * one press of its *Try again* would add every order without a reference twice (ADR-172).
   */
  const forgetChosenFile = () => upload.chooseFile(null)

  /**
   * Ends a preview that can be neither confirmed nor discarded any more: it leaves the cache, and
   * the upload step returns with why. An import that is in forgets the chosen file too.
   *
   * @param why how it ended
   * @param leftOut the rows left out, when a read found the import confirmed; none otherwise
   */
  const endPreview = (why: Ended, leftOut: readonly OrderImportRow[] = []) => {
    if (uploaded !== undefined) {
      queryClient.removeQueries({ queryKey: orderImportKey(uploaded.importId) })
    }
    setUploaded(undefined)
    setDecision(undefined)
    setEnded(why)
    setEndedLeftOut(leftOut)
    if (why === 'alreadyConfirmed') {
      forgetChosenFile()
    }
  }

  /**
   * Asks the core what became of the preview. After a moved version, an answer that was lost or the
   * hour's end, only the core knows whether the import was confirmed, and importing its file again
   * could add every order without a reference twice (ADR-172). A preview the core calls gone has ended
   * only if no confirmation of it is unanswered.
   *
   * @param whyGone what to say when the core has no such preview any more
   */
  const askWhatBecameOfPreview = async (whyGone: 'gone' | 'expired' = 'gone') => {
    const { data, error } = await read.refetch()
    const why = error instanceof RequestError ? findPreviewEndReason(error.failure) : undefined
    if (error === null && data?.data?.kind === 'CONFIRMED') {
      // The preview's rows, still at hand, name the customers of an address several share.
      const reasoned = rowsWithReasons(preview?.rows ?? [], data.data.rejected)
      endPreview(
        'alreadyConfirmed',
        reasoned.filter(({ errors }) => errors.length > 0),
      )
    } else if (why !== undefined && why !== 'stale' && !hasUnansweredConfirmation(queryClient)) {
      endPreview(why === 'gone' ? whyGone : why)
    } else if (error === null && !hasUnansweredConfirmation(queryClient)) {
      // A preview still, at a version that moved: the lost confirmation stored nothing.
      setDecision((last) => (last?.kind === 'unanswered' ? undefined : last))
    }
  }

  const endPreviewOrCheckAgain = (why: PreviewEnd) => {
    if (why === 'stale') {
      void askWhatBecameOfPreview()
    } else {
      endPreview(why)
    }
  }

  const step =
    confirmed !== undefined
      ? 'finished'
      : !inProgress
        ? 'upload'
        : rows === undefined || isConfirming
          ? 'confirm'
          : 'check'
  const confirmationHandlers: ConfirmationHandlers = {
    onConfirmed: (outcome) => {
      setDecision({ kind: 'confirmed', outcome })
      forgetChosenFile()
    },
    onNothingToImport: (rejected) => setDecision({ kind: 'nothingToImport', rejected }),
    // After a moved version an unanswered one stays so until the read that follows says what became of
    // the import: an old "gone" would end it before.
    onEnded: endPreviewOrCheckAgain,
    onUnanswered: (failure) => {
      setDecision({ kind: 'unanswered', failure })
      void askWhatBecameOfPreview()
    },
    onRefused: () => setDecision(undefined),
  }

  return (
    <>
      <ImportSteps current={step} />
      <div className={classes.layout}>
        <div className={classes.main}>
          {isOfEarlierVisit && !isAsking && ended !== 'discardedHere' && (
            <Text size="sm" className={classes.hint}>
              {t('importScreen.away.about')}
            </Text>
          )}
          {end !== undefined && <EndedMessage end={end} leftOut={leftOutAfterAll.length} />}
          {!inProgress && (
            <Card>
              <UploadStep upload={upload} />
            </Card>
          )}
          {end === 'alreadyConfirmed' && leftOutAfterAll.length > 0 && (
            <LeftOutRows count={leftOutAfterAll.length} rows={leftOutAfterAll} hasTable={false} />
          )}
          {isAsking && (
            <Card>
              <AskingStatus />
            </Card>
          )}
          {inProgress && isGoneUnproven && read.isFetching && <AskingStatus />}
          {inProgress && isGoneUnproven && !read.isFetching && etag !== undefined && (
            <LostConfirmation
              confirmation={{ importId: uploaded.importId, etag, endsAtMs: uploaded.endsAtMs }}
              failure={decision.failure}
              {...confirmationHandlers}
            />
          )}
          {inProgress && !isGoneUnproven && readFailure !== undefined && (
            <>
              <ProblemMessage
                ref={readFailureShown}
                operation="read"
                failure={readFailure}
                warning={mayBeImportedText(t, readFailure)}
                onRetry={() => void askWhatBecameOfPreview()}
              />
              {read.isFetching && <AskingStatus />}
            </>
          )}
          {inProgress && rows !== undefined && (
            <>
              {decided === undefined && shown !== undefined && (
                <PreviewSummary
                  preview={shown}
                  mayBeImported={mayBeImported}
                  headingRef={resultHeading}
                />
              )}
              {decided?.kind === 'confirmed' && (
                <ConfirmedResult
                  outcome={decided.outcome}
                  rows={rows}
                  hasTable={shown !== undefined}
                  headingRef={resultHeading}
                />
              )}
              {decided?.kind === 'nothingToImport' && (
                <NothingImported
                  rows={rows}
                  hasTable={shown !== undefined}
                  headingRef={resultHeading}
                />
              )}
            </>
          )}
        </div>
        {inProgress && !isAsking && (
          <div className={classes.side}>
            {shown !== undefined && rows !== undefined && (
              <FileFigures
                fileName={uploaded.fileName ?? t('importScreen.away.fileHeading')}
                preview={shown}
                rows={rows}
                outcome={confirmed}
                endsAtMs={uploaded.endsAtMs}
                mayBeImported={mayBeImported}
                onExpired={mustWaitToAsk ? undefined : () => void askWhatBecameOfPreview('expired')}
              />
            )}
            {shown !== undefined && etag !== undefined && confirmed === undefined && (
              <ConfirmImport
                key={shown.importId}
                preview={shown}
                etag={etag}
                endsAtMs={uploaded.endsAtMs}
                fileName={uploaded.fileName ?? t('importScreen.away.file')}
                failureWhileAway={uploaded.failureWhileAway}
                hasNothingToImport={decided?.kind === 'nothingToImport'}
                {...confirmationHandlers}
                isOutcomeUnknown={isOutcomeUnknown}
                mayBeImported={isUnanswered}
              />
            )}
            {read.isFetching && readError === null && <AskingStatus />}
            <Card>
              <UploadStep
                upload={upload}
                replacing
                areRowsShown={rows !== undefined && rows.length > 0}
                isHeld={mayBeImported}
                beside={
                  rows !== undefined &&
                  etag !== undefined &&
                  confirmed === undefined && (
                    <DiscardImport
                      key={uploaded.importId}
                      importId={uploaded.importId}
                      etag={etag}
                      onDiscarded={() => endPreview('discardedHere')}
                      onEnded={endPreviewOrCheckAgain}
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
    </>
  )
}
