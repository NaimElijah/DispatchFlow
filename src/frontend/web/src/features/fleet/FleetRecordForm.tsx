import { Text } from '@mantine/core'
import { useEffect, type ReactNode } from 'react'
import type { FieldValues, Path } from 'react-hook-form'
import { SchemaForm, type SchemaFormProps } from '../../components/form/SchemaForm.tsx'
import { FormCard } from './FormCard.tsx'
import { useFormReload } from './useFormReload.ts'

/** What a form over the fleet's records is made of, beside what every form is. */
export interface FleetRecordFormProps<TValues extends FieldValues, TParsed> extends Omit<
  SchemaFormProps<TValues, TParsed>,
  'onReload'
> {
  /** The card's heading, translated: a change form's names the record as the form holds it. */
  readonly heading: ReactNode
  /** The field that takes focus as the form opens, and once it is reloaded. */
  readonly firstField: Path<TValues>
  /**
   * Reads the records again and takes from them what the next save needs, or closes the form when its
   * record is no longer in use. It says whether they could be read. A form whose save sends no
   * version, and so is never refused as stale, leaves it out.
   */
  readonly onReload?: () => Promise<boolean>
  /** What the form says while a reload reads, and once one has failed, both translated. */
  readonly reloadTexts: { readonly reading: string; readonly failed: string }
}

/**
 * The form that adds or changes one of the fleet's records, in its card above the list.
 *
 * Its reload is {@link useFormReload}'s, and a read that fails is said in the form. One that works
 * moves focus to the first field, since the button that was pressed goes with the refusal (NFR-46).
 */
export function FleetRecordForm<TValues extends FieldValues, TParsed>({
  heading,
  firstField,
  onReload,
  reloadTexts,
  form,
  save,
  onSubmit,
  children,
  ...others
}: FleetRecordFormProps<TValues, TParsed>) {
  const reloading = useFormReload(save, async () => (await onReload?.()) ?? true)
  const { setFocus } = form
  // Once the form is drawn, and not as the reload ends: React Hook Form finds no field to focus
  // between a reset and the next render.
  useEffect(() => {
    setFocus(firstField)
  }, [setFocus, firstField, reloading.count])

  return (
    <FormCard heading={heading}>
      <SchemaForm
        {...others}
        form={form}
        save={reloading.save}
        onSubmit={(values) => {
          reloading.forgetFailure()
          return onSubmit(values)
        }}
        onReload={onReload === undefined ? undefined : () => void reloading.reload()}
      >
        {reloading.state !== 'no' && save.error !== null && (
          <Text size="sm" role="status">
            {reloading.state === 'failed' ? reloadTexts.failed : reloadTexts.reading}
          </Text>
        )}
        {children}
      </SchemaForm>
    </FormCard>
  )
}
