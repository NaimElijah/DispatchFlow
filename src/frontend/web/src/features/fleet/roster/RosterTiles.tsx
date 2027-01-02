import { formatLocalTime, formatQuantity, formatTimeRange } from '@dispatchflow/formatters'
import { useTranslation } from 'react-i18next'
import { NumberTile, NumberTiles } from '../../../components/NumberTiles.tsx'
import { useLanguage } from '../../../components/useLanguage.ts'
import type { RosterFigures } from './rosterRows.ts'

/**
 * What a date's roster adds up to: each depot that the counted vehicles use, with its opening
 * hours, how much weight those vehicles carry together, and when the first shift starts. Which
 * drivers and vehicles are counted is up to `calculateRosterFigures`.
 */
export function RosterTiles({ figures }: { readonly figures: RosterFigures }) {
  const { t } = useTranslation('fleet')
  const language = useLanguage()
  const { depots, capacityKg, earliestStart } = figures
  return (
    <NumberTiles>
      {depots.map(({ depotId, name, hours }) => (
        <NumberTile
          key={depotId}
          label={t('roster.tiles.depot')}
          value={name}
          note={
            hours ? (
              <bdi>{formatTimeRange(hours.opens, hours.closes)}</bdi>
            ) : (
              t('roster.tiles.noHours')
            )
          }
        />
      ))}
      <NumberTile
        label={t('roster.tiles.capacity')}
        value={formatQuantity(capacityKg, 'kg', language)}
      />
      {earliestStart !== undefined && (
        <NumberTile
          label={t('roster.tiles.earliestStart')}
          value={formatLocalTime(earliestStart)}
        />
      )}
    </NumberTiles>
  )
}
