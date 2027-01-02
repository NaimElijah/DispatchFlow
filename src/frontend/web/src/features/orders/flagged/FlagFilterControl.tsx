import { Button, Group, NativeSelect } from '@mantine/core'
import { useTranslation } from 'react-i18next'
import { ADDRESS_FLAGS, isFlagFilter, type FlagFilter } from './flagFilter.ts'

/** The filter's value, and what to do when the user picks another. */
export interface FlagFilterControlProps {
  readonly value: FlagFilter
  readonly onChange: (filter: FlagFilter) => void
}

/**
 * The choice of which flagged customers a list shows, with a button that shows every one, offered
 * unless *For any reason* is already chosen. The choices are in words: two broad ones, any reason
 * but an import and any reason, then one for each flag's reason (NFR-46).
 */
export function FlagFilterControl({ value, onChange }: FlagFilterControlProps) {
  const { t } = useTranslation('orders')
  return (
    <Group align="end">
      <NativeSelect
        label={t('flagged.filter.label')}
        value={value}
        onChange={(event) => {
          const chosen = event.currentTarget.value
          if (isFlagFilter(chosen)) {
            onChange(chosen)
          }
        }}
        data={[
          { value: 'withoutImport', label: t('flagged.filter.withoutImport') },
          { value: 'any', label: t('flagged.filter.any') },
          ...ADDRESS_FLAGS.map((flag) => ({ value: flag, label: t(`addressFlags.${flag}`) })),
        ]}
      />
      {value === 'any' ? null : (
        <Button variant="default" onClick={() => onChange('any')}>
          {t('flagged.showEvery')}
        </Button>
      )}
    </Group>
  )
}
