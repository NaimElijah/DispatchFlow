import { Loader, Paper, Stack, Title } from '@mantine/core'
import { useId, useRef } from 'react'
import { useTranslation } from 'react-i18next'
import { OpenPlan } from './OpenPlan.tsx'
import type { PlanDate } from './planDate.ts'
import { usePlansOnDate } from './planQueries.ts'
import { ReadFailure } from './ReadFailure.tsx'
import { SolveControls } from './solve/SolveControls.tsx'

/**
 * A delivery date's plan and its solve: the date's one plan that isn't cancelled (BR-34) with its
 * solve controls, or the offer to open one (FR-15).
 *
 * Several of its steps take away the button that was just pressed. The panel then takes the focus,
 * so a keyboard or screen-reader user stays here rather than at the top of the page (WCAG 2.4.3).
 */
export function PlanPanel({ date }: { readonly date: PlanDate }) {
  const { t } = useTranslation('planning')
  const titleId = useId()
  const panel = useRef<HTMLElement>(null)
  const plans = usePlansOnDate(date)
  const plan = plans.data?.find(({ status }) => status.kind !== 'CANCELLED')
  const focusPanel = () => panel.current?.focus()

  return (
    <Paper
      component="section"
      ref={panel}
      tabIndex={-1}
      aria-labelledby={titleId}
      withBorder
      p="md"
    >
      <Stack gap="sm">
        <Title id={titleId} order={2} size="h4">
          {t('solve.title')}
        </Title>
        {plans.isPending && <Loader size="sm" aria-label={t('loading')} />}
        {plan === undefined && (
          <ReadFailure error={plans.error} onRetry={() => void plans.refetch()} />
        )}
        {plan !== undefined && (
          <SolveControls key={plan.planId} planId={plan.planId} date={date} onMoved={focusPanel} />
        )}
        {plans.isSuccess && plan === undefined && <OpenPlan date={date} onOpened={focusPanel} />}
      </Stack>
    </Paper>
  )
}
