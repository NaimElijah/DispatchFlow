import { Text } from '@mantine/core'
import { useEffect, useState, type ReactNode } from 'react'
import type { FieldValues, Path } from 'react-hook-form'
import { SchemaForm, type SchemaFormProps } from '../../components/form/SchemaForm.tsx'
import { FormCard } from './FormCard.tsx'

/** What a form over the fleet's records is made of, beside what every form is. */
export interface RegisterFormProps<TValues extends FieldValues, TParsed> extends Omit<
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
 * It reloads without losing anything unsaid. Until the records are read the refusal stays and the
 * fields are locked: an edit made meanwhile would be lost. A read that fails is said in the form,
 * which keeps its input and still offers the reload. One that works takes the refusal away, and moves
 * focus to the first field, since the button that was pressed goes with the refusal (NFR-46).
 */
export function RegisterForm<TValues extends FieldValues, TParsed>({
  heading,
  firstField,
  onReload,
  reloadTexts,
  form,
  save,
  onSubmit,
  children,
  ...others
}: RegisterFormProps<TValues, TParsed>) {
  const [reloading, setReloading] = useState<'no' | 'underway' | 'failed'>('no')
  const [reloads, setReloads] = useState(0)
  const { setFocus } = form
  // Once it is drawn, and not as the reload ends: React Hook Form finds no field to focus between a
  // reset and the next render.
  useEffect(() => {
    setFocus(firstField)
  }, [setFocus, firstField, reloads])

  const reload = async (reread: () => Promise<boolean>) => {
    if (reloading === 'underway') {
      return
    }
    setReloading('underway')
    const isReread = await reread()
    setReloading(isReread ? 'no' : 'failed')
    if (isReread) {
      save.reset()
      setReloads((count) => count + 1)
    }
  }

  return (
    <FormCard heading={heading}>
      <SchemaForm
        {...others}
        form={form}
        save={{
          isPending: save.isPending || reloading === 'underway',
          error: save.error,
          // The refusal goes once the reload has read, not as it is pressed.
          reset: () => undefined,
        }}
        onSubmit={(values) => {
          // A failure of this save is its own, not the last reload's.
          setReloading('no')
          return onSubmit(values)
        }}
        onReload={onReload === undefined ? undefined : () => void reload(onReload)}
      >
        {reloading !== 'no' && save.error !== null && (
          <Text size="sm" role="status">
            {reloading === 'failed' ? reloadTexts.failed : reloadTexts.reading}
          </Text>
        )}
        {children}
      </SchemaForm>
    </FormCard>
  )
}
