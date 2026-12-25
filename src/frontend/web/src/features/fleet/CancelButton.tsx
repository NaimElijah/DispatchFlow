import { Button } from '@mantine/core'
import { useTranslation } from 'react-i18next'
import { useSchemaFormState } from '../../components/form/schemaFormState.ts'

/** Closes a form with nothing sent; it waits while a save is on its way, which it can't stop. */
export function CancelButton({ onCancel }: { readonly onCancel: () => void }) {
  const { t } = useTranslation('fleet')
  const { pending } = useSchemaFormState()
  return (
    <Button variant="default" disabled={pending} onClick={onCancel}>
      {t('cancel')}
    </Button>
  )
}
