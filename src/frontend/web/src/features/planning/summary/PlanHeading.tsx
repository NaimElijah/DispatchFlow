import { formatLocalDate } from '@dispatchflow/formatters'
import { VisuallyHidden } from '@mantine/core'
import type { ReactNode } from 'react'
import { Trans, useTranslation } from 'react-i18next'
import { PageHeader } from '../../../components/PageHeader.tsx'
import { StatusBadge } from '../../../components/StatusBadge.tsx'
import type { Tone } from '../../../components/tone.ts'
import type { DeliveryDate } from '../../../lib/deliveryDate.ts'
import classes from './PlanHeading.module.css'
import type { PlanStatusKind, SolveProgress } from '../planQueries.ts'

/** What each state's badge says by its colour. */
const STATUS_TONES = {
  DRAFT: 'plain',
  SOLVING: 'plain',
  READY: 'good',
  PUBLISHED: 'good',
  COMPLETED: 'good',
  CANCELLED: 'plain',
  ABANDONED: 'plain',
} as const satisfies Record<PlanStatusKind, Tone>

/** The date, and what is known of its plan. */
export interface PlanHeadingProps {
  readonly date: DeliveryDate
  /** The plan's state, or `undefined` while it isn't known or the date has no plan. */
  readonly status: PlanStatusKind | undefined
  /** What the plan's running solve is doing, or `undefined` while none runs. */
  readonly solvePhase: SolveProgress['phase']['kind'] | undefined
}

/** The date's own element in the heading: a machine-readable `<time>`, isolated for direction. */
function DeliveryDateText({ date, children }: { date: DeliveryDate; children?: ReactNode }) {
  return (
    <bdi>
      <time dateTime={date}>{children}</time>
    </bdi>
  )
}

/** The page's heading: the plan's date, its state, and what its running solve is doing (FR-16). */
export function PlanHeading({ date, status, solvePhase }: PlanHeadingProps) {
  const { t } = useTranslation('planning')
  return (
    <PageHeader
      title={
        <Trans
          t={t}
          i18nKey="heading"
          values={{ date: formatLocalDate(date) }}
          components={{ date: <DeliveryDateText date={date} /> }}
        />
      }
      badge={
        // One live region that is always there, so each change of state or phase is announced.
        <div role="status" className={classes.state}>
          {status !== undefined && (
            <StatusBadge tone={STATUS_TONES[status]}>
              <Trans
                t={t}
                i18nKey="planStatus"
                values={{ status: t(`status.${status}`) }}
                components={{ word: <VisuallyHidden component="span" /> }}
              />
            </StatusBadge>
          )}
          {solvePhase !== undefined && <span>{t(`solve.phase.${solvePhase}`)}</span>}
        </div>
      }
    />
  )
}
