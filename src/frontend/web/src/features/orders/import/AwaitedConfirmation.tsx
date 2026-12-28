import { Group, Loader, Text } from '@mantine/core'
import { useId } from 'react'
import { useTranslation } from 'react-i18next'
import { Card } from '../../../components/Card.tsx'
import classes from './ImportScreen.module.css'

/** Says that the core is being asked what became of the preview, for as long as it is (NFR-46). */
export function AskingStatus() {
  const { t } = useTranslation('orders')
  return (
    <Group gap="xs" role="status">
      <Loader size="xs" />
      <Text size="sm">{t('importScreen.ended.asking')}</Text>
    </Group>
  )
}

/**
 * What a dispatcher who left during a confirmation finds before its answer came: that it is on its
 * way still, in a status line (NFR-46), and nothing to press. Its result takes this card's place.
 */
export function AwaitedConfirmation() {
  const { t } = useTranslation('orders')
  const headingId = useId()
  return (
    <Card aria-labelledby={headingId}>
      <h2 id={headingId} className={classes.summaryHeading}>
        {t('importScreen.away.pending')}
      </h2>
      <Group gap="xs" role="status">
        <Loader size="xs" />
        <Text size="sm">{t('importScreen.confirm.confirming')}</Text>
      </Group>
      <Text size="sm" className={classes.more}>
        {t('importScreen.away.pendingText')}
      </Text>
    </Card>
  )
}
