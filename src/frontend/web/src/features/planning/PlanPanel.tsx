import { Loader, Stack, Title } from '@mantine/core'
import { useId } from 'react'
import { useTranslation } from 'react-i18next'
import { Card } from '../../components/Card.tsx'
import { LeftOutOfPlan } from './dropped/LeftOutOfPlan.tsx'
import { OpenPlan } from './OpenPlan.tsx'
import type { DeliveryDate } from '../../lib/deliveryDate.ts'
import { usePlansOnDate } from './planQueries.ts'
import { ReadFailure } from './ReadFailure.tsx'
import { SolveControls } from './solve/SolveControls.tsx'
import { useKeptFocus } from './useKeptFocus.ts'

/**
 * A delivery date's plan and its solve: the date's one plan that isn't cancelled (BR-34) with its
 * solve controls, or the offer to open one (FR-15). Below them comes what the solved plan leaves out.
 */
export function PlanPanel({ date }: { readonly date: DeliveryDate }) {
  const { t } = useTranslation('planning')
  const titleId = useId()
  const keptFocus = useKeptFocus<HTMLDivElement>()
  const plans = usePlansOnDate(date)
  const plan = plans.data?.find(({ status }) => status.kind !== 'CANCELLED')

  return (
    <>
      <Card {...keptFocus} tabIndex={-1} aria-labelledby={titleId}>
        <Stack gap="sm">
          <Title id={titleId} order={2} size="h4">
            {t('solve.title')}
          </Title>
          {plans.isPending && <Loader size="sm" aria-label={t('loading')} />}
          {plan === undefined && (
            <ReadFailure error={plans.error} onRetry={() => void plans.refetch()} />
          )}
          {plan !== undefined && (
            <SolveControls key={plan.planId} planId={plan.planId} date={date} />
          )}
          {plans.isSuccess && plan === undefined && <OpenPlan date={date} />}
        </Stack>
      </Card>
      {plan !== undefined && <LeftOutOfPlan key={plan.planId} planId={plan.planId} date={date} />}
    </>
  )
}
