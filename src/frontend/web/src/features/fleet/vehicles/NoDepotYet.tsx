import { Alert, Button, Group, Stack } from '@mantine/core'
import { useEffect, useRef } from 'react'
import { useTranslation } from 'react-i18next'
import { TextLink } from '../../../components/TextLink.tsx'

/**
 * What stands in the add form's place while no depot is in use: a vehicle needs one to start and
 * end at (BR-40), so it says to add a depot first, and focus goes to the link that leads there.
 */
export function NoDepotYet({ onClose }: { readonly onClose: () => void }) {
  const { t } = useTranslation('fleet')
  const link = useRef<HTMLAnchorElement>(null)
  useEffect(() => {
    link.current?.focus()
  }, [])

  return (
    <Stack gap="md">
      <Alert color="yellow" role="status">
        {t('vehicleForm.noDepot')}
      </Alert>
      <Group gap="sm">
        <TextLink ref={link} to="/fleet/depots">
          {t('vehicleForm.toDepots')}
        </TextLink>
        <Button variant="default" onClick={onClose}>
          {t('cancel')}
        </Button>
      </Group>
    </Stack>
  )
}
