import { Stack, Text, Title } from '@mantine/core'
import type { TFunction } from 'i18next'
import { useEffect, useId, useMemo, useRef } from 'react'
import { useTranslation } from 'react-i18next'
import { Card } from '../../../components/Card.tsx'
import { DataTable } from '../../../components/DataTable.tsx'
import { createDataTableColumns } from '../../../components/dataTableColumns.ts'
import { formatPhoneNumber } from '../../../components/form/fields/formatPhoneNumber.ts'
import type { LikelyDuplicate } from './likelyDuplicates.ts'
import classes from './LikelyDuplicatesWarning.module.css'

const columnHelper = createDataTableColumns<LikelyDuplicate>()

/** What a likely duplicate shares with the customer being saved, in words (NFR-46). */
function samePhoneOrAddressText(duplicate: LikelyDuplicate, t: TFunction<'orders'>): string {
  if (duplicate.samePhone && duplicate.sameAddress) {
    return t('customerForm.duplicates.sameBoth')
  }
  return duplicate.samePhone
    ? t('customerForm.duplicates.samePhone')
    : t('customerForm.duplicates.sameAddress')
}

/** The table's columns. Names, phones and addresses mix Hebrew with Latin, so each sits in `<bdi>`. */
function columnsFor(t: TFunction<'orders'>) {
  return columnHelper.columns([
    columnHelper.accessor((duplicate) => duplicate.customer.name, {
      id: 'name',
      header: t('customerForm.duplicates.name'),
      cell: ({ getValue }) => <bdi className={classes.anyText}>{getValue()}</bdi>,
    }),
    columnHelper.accessor((duplicate) => duplicate.customer.phone, {
      id: 'phone',
      header: t('customerForm.duplicates.phone'),
      cell: ({ getValue }) => (
        <bdi dir="ltr" className={classes.phone}>
          {formatPhoneNumber(getValue())}
        </bdi>
      ),
    }),
    columnHelper.accessor((duplicate) => duplicate.customer.address, {
      id: 'address',
      header: t('customerForm.duplicates.address'),
      cell: ({ getValue }) => <bdi className={classes.anyText}>{getValue()}</bdi>,
    }),
    columnHelper.display({
      id: 'shared',
      header: t('customerForm.duplicates.shared'),
      cell: ({ row }) => samePhoneOrAddressText(row.original, t),
    }),
  ])
}

/** What the warning shows. */
export interface LikelyDuplicatesWarningProps {
  /** The active customers with the same phone or address, by name, at least one. */
  readonly duplicates: readonly LikelyDuplicate[]
}

/**
 * The warning the customer form shows when the customer about to be saved likely exists already
 * (FR-212). It shows each active customer with the same phone or address: its name, phone and
 * address, and in words which of the two it shares. The warning never refuses the save: it says
 * what to do if it is the same customer, and how to save if it isn't. It takes the focus as it
 * appears, so a keyboard or screen-reader user meets it before pressing Save again, and a screen
 * reader reads out what to do.
 */
export function LikelyDuplicatesWarning({ duplicates }: LikelyDuplicatesWarningProps) {
  const { t } = useTranslation('orders')
  const titleId = useId()
  const explanationId = useId()
  const card = useRef<HTMLElement>(null)
  const columns = useMemo(() => columnsFor(t), [t])
  useEffect(() => {
    card.current?.focus()
  }, [])

  return (
    <div className={classes.warning}>
      <Card
        ref={card}
        tone="warning"
        tabIndex={-1}
        aria-labelledby={titleId}
        aria-describedby={explanationId}
      >
        <Stack gap="sm">
          <Title order={2} size="h4" id={titleId}>
            {t('customerForm.duplicates.title')}
          </Title>
          <Text size="sm" id={explanationId}>
            {t('customerForm.duplicates.explanation')}
          </Text>
          <div className={classes.list}>
            <DataTable
              caption={t('customerForm.duplicates.caption')}
              columns={columns}
              rows={duplicates}
              getRowId={(duplicate) => duplicate.customer.customerId}
              emptyText=""
            />
          </div>
        </Stack>
      </Card>
    </div>
  )
}
