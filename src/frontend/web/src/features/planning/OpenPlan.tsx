import { Button, Loader, Text } from '@mantine/core'
import { useTranslation } from 'react-i18next'
import { ProblemMessage } from '../../components/ProblemMessage.tsx'
import { RequestError } from '../../lib/problems.ts'
import type { PlanDate } from './planDate.ts'
import { useOpenPlan } from './planQueries.ts'

/** The date to open a plan for, and what to do once it has one. */
export interface OpenPlanProps {
  readonly date: PlanDate
  /** Called once the date has a plan, as this offer is about to give way to it. */
  readonly onOpened: () => void
}

/**
 * Says that a date has no plan, and offers to open one (FR-15). Whether the date may have one is the
 * core's to say (BR-118), so a past date's refusal shows here too.
 */
export function OpenPlan({ date, onOpened }: OpenPlanProps) {
  const { t } = useTranslation('planning')
  const opening = useOpenPlan(date, onOpened)
  const open = () => {
    // A second press while the first is on its way would open nothing more, and be refused.
    if (!opening.isPending) {
      opening.mutate()
    }
  }

  return (
    <>
      {opening.error instanceof RequestError && (
        <ProblemMessage operation="write" failure={opening.error.failure} onRetry={open} />
      )}
      <Text>{t('noPlan')}</Text>
      <Button
        w="fit-content"
        onClick={open}
        aria-busy={opening.isPending}
        leftSection={opening.isPending ? <Loader size="xs" color="white" /> : undefined}
      >
        {t('openPlan')}
      </Button>
    </>
  )
}
