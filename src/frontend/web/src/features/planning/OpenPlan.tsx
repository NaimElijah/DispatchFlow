import { Button, Loader, Text } from '@mantine/core'
import { useTranslation } from 'react-i18next'
import { ProblemMessage } from '../../components/ProblemMessage.tsx'
import { RequestError } from '../../lib/problems.ts'
import type { DeliveryDate } from '../../lib/deliveryDate.ts'
import { useOpenPlan, useReadPlansAgain } from './planQueries.ts'

/**
 * Says that a date has no plan, and offers to open one (FR-15). Whether the date may have one is the
 * core's to say (BR-118), so a past date's refusal shows here too.
 */
export function OpenPlan({ date }: { readonly date: DeliveryDate }) {
  const { t } = useTranslation('planning')
  const opening = useOpenPlan(date)
  const readPlansAgain = useReadPlansAgain(date)
  const openPlan = () => {
    // A second press while the first is on its way would open nothing more, and be refused.
    if (!opening.isPending) {
      opening.mutate()
    }
  }

  return (
    <>
      {opening.error instanceof RequestError && (
        <ProblemMessage
          operation="write"
          failure={opening.error.failure}
          onRetry={openPlan}
          onReload={() => {
            opening.reset()
            void readPlansAgain()
          }}
        />
      )}
      <Text>{t('noPlan')}</Text>
      <Button
        w="fit-content"
        onClick={openPlan}
        aria-busy={opening.isPending}
        leftSection={opening.isPending ? <Loader size="xs" color="white" /> : undefined}
      >
        {t('openPlan')}
      </Button>
    </>
  )
}
