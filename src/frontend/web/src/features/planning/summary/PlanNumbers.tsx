import { formatDistance, formatDuration, formatNumber } from '@dispatchflow/formatters'
import { useTranslation } from 'react-i18next'
import { NumberTile, NumberTiles } from '../../../components/NumberTiles.tsx'
import { useLanguage } from '../../../components/useLanguage.ts'
import type { PlanWorkspace } from '../planQueries.ts'
import { planTotalsOf } from './planTotals.ts'

/** What stands for a figure the core doesn't give, with words under it that say so. */
const NO_FIGURE = '–'

/** The six figures that sum a solved plan up, above its routes. */
export function PlanNumbers({ plan }: { readonly plan: PlanWorkspace }) {
  const { t } = useTranslation('planning')
  const language = useLanguage()
  const { orders, planned, dropped, vehicles, distanceMetres, drivingSeconds } = planTotalsOf(plan)

  return (
    <NumberTiles>
      <NumberTile label={t('numbers.orders')} value={formatNumber(orders, language)} />
      <NumberTile label={t('numbers.planned')} value={formatNumber(planned, language)} />
      <NumberTile label={t('numbers.dropped')} value={formatNumber(dropped, language)} />
      <NumberTile label={t('numbers.vehicles')} value={formatNumber(vehicles, language)} />
      <NumberTile
        label={t('numbers.distance')}
        {...(distanceMetres === undefined
          ? { value: NO_FIGURE, note: t('numbers.notKnown') }
          : { value: formatDistance(distanceMetres, language) })}
      />
      <NumberTile
        label={t('numbers.driving')}
        {...(drivingSeconds === undefined
          ? { value: NO_FIGURE, note: t('numbers.notKnown') }
          : { value: formatDuration(drivingSeconds, language) })}
      />
    </NumberTiles>
  )
}
