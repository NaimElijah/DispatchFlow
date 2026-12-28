import { List, Stack, Text } from '@mantine/core'
import { useTranslation } from 'react-i18next'
import { Card } from '../../../components/Card.tsx'
import { TextLink } from '../../../components/TextLink.tsx'
import { problemText, shownParams } from '../../../lib/problemText.ts'
import type { Drivers } from '../../../lib/useDrivers.ts'
import type { FleetRegister } from '../../../lib/useFleetRegister.ts'
import type { FilledRoster } from './rosterQueries.ts'

/** The reason to skip a driver that is about their account, not their defaults (ADR-062). */
const NOT_AN_ACTIVE_DRIVER = 'NOT_AN_ACTIVE_DRIVER'

/** Leads to the drivers, underlined: in a sentence its colour alone is too close to the text's. */
function DriversLink() {
  const { t } = useTranslation('fleet')
  return (
    <TextLink to="/fleet/drivers" underline="always">
      {t('roster.toDrivers')}
    </TextLink>
  )
}

/** What a fill did, and the records that name what it skipped. */
export interface FillOutcomeProps {
  readonly outcome: FilledRoster
  readonly drivers: Drivers['drivers']
  readonly vehicles: FleetRegister['vehicles']
  /** Whether no read is on its way or has failed: until then, whom they lack may only be new. */
  readonly areRecordsCurrent: boolean
}

/**
 * Says how many drivers a fill gave a value, and lists each one it skipped with the reason, and the
 * default vehicle or the time the reason is about (FR-189). A reason's own next step speaks of a form's
 * field, so one next step for all of them leads to the drivers' defaults instead. An account that may
 * not drive has a text of its own: no default helps it.
 */
export function FillOutcome({ outcome, drivers, vehicles, areRecordsCurrent }: FillOutcomeProps) {
  const { t } = useTranslation('fleet')
  const { t: tProblems } = useTranslation('problems')
  const { filled, skipped } = outcome
  const driverOf = (accountId: string) => drivers.find((each) => each.accountId === accountId)
  const vehicleOf = (vehicleId: unknown) => vehicles.find((each) => each.vehicleId === vehicleId)
  const nameOf = (accountId: string) => {
    const driver = driverOf(accountId)
    return driver === undefined
      ? t('roster.unknownDriver')
      : (driver.name ?? t('drivers.anonymized'))
  }
  /** What the reason is about: the default vehicle, or the time the clock skips. */
  const subjectOf = (params: FilledRoster['skipped'][number]['params']) =>
    params.vehicle === undefined
      ? shownParams(params).localTime
      : (vehicleOf(params.vehicle)?.name ?? t('drivers.unknownVehicle'))
  const canNameAll =
    areRecordsCurrent ||
    skipped.every(
      ({ accountId, params }) =>
        driverOf(accountId) !== undefined &&
        (params.vehicle === undefined || vehicleOf(params.vehicle) !== undefined),
    )

  if (filled.length === 0 && skipped.length === 0 && !drivers.some(({ active }) => active)) {
    return (
      <Card tone="warning">
        <Text size="sm">
          {t('roster.noDriverInUse')} <DriversLink />
        </Text>
      </Card>
    )
  }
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
            {canNameAll && (
              <List size="sm">
                {skipped.map(({ accountId, code, params }) => {
                  const subject = subjectOf(params)
                  return (
                    <List.Item key={accountId}>
                      <strong>
                        <bdi>{nameOf(accountId)}</bdi>
                      </strong>
                      {subject !== undefined && (
                        <>
                          {' · '}
                          <bdi>{subject}</bdi>
                        </>
                      )}
                      <div>
                        {code === NOT_AN_ACTIVE_DRIVER
                          ? t('roster.skippedAccount')
                          : problemText(tProblems, code, params).text}
                      </div>
                    </List.Item>
                  )
                })}
              </List>
            )}
            {skipped.some(({ code }) => code !== NOT_AN_ACTIVE_DRIVER) && (
              <Text size="sm">
                {t('roster.skippedNextStep')} <DriversLink />
              </Text>
            )}
          </>
        )}
      </Stack>
    </Card>
  )
}
