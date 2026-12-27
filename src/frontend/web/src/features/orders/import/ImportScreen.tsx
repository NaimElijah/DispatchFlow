import { formatInstantDateTime } from '@dispatchflow/formatters'
import { Stack, Text, VisuallyHidden } from '@mantine/core'
import { useQueryClient } from '@tanstack/react-query'
import { useEffect, useId, useRef, useState, type Ref } from 'react'
import { useTranslation } from 'react-i18next'
import { Card } from '../../../components/Card.tsx'
import { PageHeader } from '../../../components/PageHeader.tsx'
import { ProblemMessage } from '../../../components/ProblemMessage.tsx'
import { usePageTitle } from '../../../components/usePageTitle.ts'
import { RequestError } from '../../../lib/problems.ts'
import classes from './ImportScreen.module.css'
import {
  ORDER_IMPORTS_KEY,
  orderImportKey,
  useOrderImport,
  type OrderImportPreview,
} from './orderImport.ts'
import { PreviewTable } from './PreviewTable.tsx'
import { RowErrors } from './RowErrors.tsx'
import { UploadStep } from './UploadStep.tsx'

/**
 * How many rejected rows the card lists with their reasons before it points at the table, which
 * lists them all with theirs: a file of last week's orders rejects every row, and would push the
 * table four screens down.
 */
const LISTED_IN_SUMMARY = 5

/** The import's three steps, in order; confirming is #231's. */
const STEPS = ['upload', 'check', 'confirm'] as const

type Step = (typeof STEPS)[number]

/** The steps as the picture shows them: the ones done ticked, the current one in the accent. */
function ImportSteps({ current }: { readonly current: Step }) {
  const { t } = useTranslation('orders')
  const currentIndex = STEPS.indexOf(current)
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
 * How many rows the preview's check rejected and how many should import, and the first rejected
 * rows by their number with their reasons and what to fix (FR-204, FR-312, NFR-144); the table
 * lists every one. The count is the preview's and no promise: confirming checks every row again
 * (ADR-172 decision 2). With every row rejected there is nothing to confirm (FR-413), so it says
 * to fix the file instead. Its heading takes the focus when a new preview arrives (NFR-46).
 */
function PreviewSummary({
  preview,
  headingRef,
}: {
  readonly preview: OrderImportPreview
  readonly headingRef: Ref<HTMLHeadingElement>
}) {
  const { t } = useTranslation('orders')
  const headingId = useId()
  const shouldImport = preview.rows.length - preview.rejectedRows
  const shouldImportText = t('importScreen.summary.shouldImport', { count: shouldImport })

  if (preview.rejectedRows === 0) {
    return (
      <Card tone="good" aria-labelledby={headingId}>
        <h2 id={headingId} ref={headingRef} tabIndex={-1} className={classes.summaryHeading}>
          {t('importScreen.summary.clean')}
        </h2>
        <Text size="sm">{shouldImportText}</Text>
      </Card>
    )
  }
  const rejected = preview.rows.filter((row) => row.errors.length > 0)
  const unlisted = rejected.length - LISTED_IN_SUMMARY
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
          : `${t('importScreen.summary.leftOut')} ${shouldImportText}`}
      </Text>
      <ul className={classes.rejectedRows}>
        {rejected.slice(0, LISTED_IN_SUMMARY).map((row) => (
          <li key={row.row}>
            <strong>{t('importScreen.summary.row', { row: row.row })}</strong>
            <RowErrors errors={row.errors} withNextStep />
          </li>
        ))}
      </ul>
      {unlisted > 0 && <Text size="sm">{t('importScreen.summary.more', { count: unlisted })}</Text>}
    </Card>
  )
}

/** The file's name and figures, and when its preview expires, beside the rows. */
function FileFigures({
  fileName,
  preview,
}: {
  readonly fileName: string
  readonly preview: OrderImportPreview
}) {
  const { t } = useTranslation('orders')
  const headingId = useId()
  const figures = [
    { label: t('importScreen.file.rows'), value: preview.rows.length, tone: 'plain' },
    {
      label: t('importScreen.file.shouldImport'),
      value: preview.rows.length - preview.rejectedRows,
      tone: 'good',
    },
    { label: t('importScreen.file.rejected'), value: preview.rejectedRows, tone: 'refused' },
  ] as const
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
      <Text size="sm" className={classes.expires}>
        {t('importScreen.file.expires', {
          time: formatInstantDateTime(new Date(preview.expiresAt)),
        })}
      </Text>
    </Card>
  )
}

/** The file that was uploaded last: its import's ID and its name, which the core doesn't keep. */
interface Uploaded {
  readonly importId: string
  readonly fileName: string
}

/**
 * The import screen's first half (FR-10, FR-203, FR-204, ADR-086, ADR-172), as
 * `docs/design/import.png` draws it: a dispatcher uploads an orders file, then sees how many rows
 * should import and how many are rejected, each rejected row with its reasons, and every row in a
 * table. A file the core can't read shows why. The preview and its `ETag` stay in the query cache,
 * in memory only (NFR-269), for confirming or discarding it, which #231 adds under the file's
 * figures; leaving the screen drops them. The page's title and path hold no file name, which may name a customer (ADR-076).
 */
export function ImportScreen() {
  const { t } = useTranslation('orders')
  const { t: tShell } = useTranslation('shell')
  const title = t('importScreen.title')
  usePageTitle(title)
  const [uploaded, setUploaded] = useState<Uploaded>()
  const read = useOrderImport(uploaded?.importId)
  const preview = read.data?.data?.kind === 'PREVIEWED' ? read.data.data : undefined
  const queryClient = useQueryClient()
  const summaryHeading = useRef<HTMLHeadingElement>(null)
  const shownImportId = preview?.importId

  useEffect(() => {
    if (shownImportId !== undefined) {
      summaryHeading.current?.focus()
    }
  }, [shownImportId])

  // The rows are personal data: none stays in memory once the screen is left (NFR-269).
  useEffect(() => () => queryClient.removeQueries({ queryKey: ORDER_IMPORTS_KEY }), [queryClient])

  const onUploaded = (importId: string, fileName: string) => {
    if (uploaded !== undefined && uploaded.importId !== importId) {
      queryClient.removeQueries({ queryKey: orderImportKey(uploaded.importId) })
    }
    setUploaded({ importId, fileName })
  }

  return (
    <Stack>
      <PageHeader title={title} path={[tShell('navigation.orders'), tShell('navigation.import')]} />
      <ImportSteps current={preview === undefined ? 'upload' : 'check'} />
      <div className={classes.layout}>
        <div className={classes.main}>
          {uploaded === undefined && (
            <Card>
              <UploadStep onUploaded={onUploaded} />
            </Card>
          )}
          {read.error instanceof RequestError && (
            <ProblemMessage
              operation="read"
              failure={read.error.failure}
              onRetry={() => void read.refetch()}
            />
          )}
          {preview !== undefined && (
            <>
              <PreviewSummary preview={preview} headingRef={summaryHeading} />
              <Card>
                <PreviewTable key={preview.importId} rows={preview.rows} />
              </Card>
            </>
          )}
        </div>
        {uploaded !== undefined && (
          <div className={classes.side}>
            {preview !== undefined && (
              <FileFigures fileName={uploaded.fileName} preview={preview} />
            )}
            <Card>
              <UploadStep onUploaded={onUploaded} replacing />
            </Card>
          </div>
        )}
      </div>
    </Stack>
  )
}
