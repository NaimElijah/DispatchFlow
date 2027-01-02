import { Alert, Button, Group, Stack } from '@mantine/core'
import { useEffect, useRef } from 'react'
import { useTranslation } from 'react-i18next'
import { TextLink } from '../../components/TextLink.tsx'

/** What stands in a form's place. */
export interface NothingToChooseProps {
  /** What the form needs and there is none of, and what to do about it, already translated. */
  readonly text: string
  /** The page where the missing record is added, when the app has one, its label translated. */
  readonly link?: { readonly to: '/fleet/depots' | '/fleet/vehicles'; readonly label: string }
  readonly onClose: () => void
}

/**
 * What stands in the place of a form, one that adds or one that changes, while a choice it requires
 * has nothing to offer, such as a vehicle's depot (BR-40). It says what is missing, and focus goes
 * to the link to the page where that record is added, or to the cancel button when no page adds
 * one.
 */
export function NothingToChoose({ text, link, onClose }: NothingToChooseProps) {
  const { t } = useTranslation('fleet')
  const linkElement = useRef<HTMLAnchorElement>(null)
  const cancelButton = useRef<HTMLButtonElement>(null)
  useEffect(() => {
    const target = linkElement.current ?? cancelButton.current
    target?.focus()
  }, [])

  return (
    <Stack gap="md">
      <Alert color="yellow" role="status">
        {text}
      </Alert>
      <Group gap="sm">
        {link !== undefined && (
          <TextLink ref={linkElement} to={link.to}>
            {link.label}
          </TextLink>
        )}
        <Button ref={cancelButton} variant="default" onClick={onClose}>
          {t('cancel')}
        </Button>
      </Group>
    </Stack>
  )
}
