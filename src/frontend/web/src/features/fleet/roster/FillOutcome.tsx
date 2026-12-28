import { List, Stack, Text } from '@mantine/core'
import { useTranslation } from 'react-i18next'
import { Card } from '../../../components/Card.tsx'
import { TextLink } from '../../../components/TextLink.tsx'
import { problemText } from '../../../lib/problemText.ts'
import type { Drivers } from '../../../lib/useDrivers.ts'
import type { FleetRegister } from '../../../lib/useFleetRegister.ts'
import type { FilledRoster } from './rosterQueries.ts'

/** What a fill did, and the records that name what it skipped. */
export interface FillOutcomeProps {
  readonly outcome: FilledRoster
  readonly drivers: Drivers['drivers']
  readonly vehicles: FleetRegister['vehicles']
}

/**
 * Says how many drivers a fill gave a value, and lists each one it skipped with the reason, and the
 * default vehicle when the reason is about it (FR-189). A reason's own next step speaks of a form's
 * field, so one next step for all of them leads to the drivers' defaults instead.
 */
export function FillOutcome({ outcome, drivers, vehicles }: FillOutcomeProps) {
  const { t } = useTranslation('fleet')
  const { t: tProblems } = useTranslation('problems')
  const { filled, skipped } = outcome
  const nameOf = (accountId: string) => {
    const driver = drivers.find((each) => each.accountId === accountId)
    return driver === undefined
      ? t('roster.unknownDriver')
      : (driver.name ?? t('drivers.anonymized'))
  }
  const vehicleNameOf = (vehicleId: unknown) =>
    vehicles.find((each) => each.vehicleId === vehicleId)?.name

  return (
    <Card tone={skipped.length === 0 ? 'good' : 'warning'}>
      <Stack gap="xs">
        <Text size="sm">
          {filled.length === 0 && skipped.length === 0
            ? t('roster.nothingToFill')
            : t('roster.filled', { filled: filled.length })}
        </Text>
        {skipped.length > 0 && (
          <>
            <Text size="sm">{t('roster.skipped', { skipped: skipped.length })}</Text>
            <List size="sm">
              {skipped.map(({ accountId, code, params }) => {
                const vehicleName = vehicleNameOf(params.vehicle)
                return (
                  <List.Item key={accountId}>
                    <strong>
                      <bdi>{nameOf(accountId)}</bdi>
                    </strong>
                    {vehicleName !== undefined && (
                      <>
                        {' · '}
                        <bdi>{vehicleName}</bdi>
                      </>
                    )}
                    <div>{problemText(tProblems, code, params).text}</div>
                  </List.Item>
                )
              })}
            </List>
            <Text size="sm">
              {t('roster.skippedNextStep')}{' '}
              <TextLink to="/fleet/drivers">{t('roster.toDrivers')}</TextLink>
            </Text>
          </>
        )}
      </Stack>
    </Card>
  )
}
