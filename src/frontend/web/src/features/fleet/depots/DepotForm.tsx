import { depotSchema, type DepotFormValues, type ParsedDepot } from '@dispatchflow/schemas'
import { Alert, Button, Group, Stack, Text } from '@mantine/core'
import { useQueryClient } from '@tanstack/react-query'
import { useEffect, useId, useState, type ClipboardEvent, type ReactNode } from 'react'
import { useFormState, useWatch } from 'react-hook-form'
import { Trans, useTranslation } from 'react-i18next'
import { Card } from '../../../components/Card.tsx'
import { NumberField } from '../../../components/form/fields/NumberField.tsx'
import { TextField } from '../../../components/form/fields/TextField.tsx'
import { TimeWindowField } from '../../../components/form/fields/TimeWindowField.tsx'
import type { FieldFor } from '../../../components/form/planProblem.ts'
import { SaveButton } from '../../../components/form/SaveButton.tsx'
import { SchemaForm, type FormSave } from '../../../components/form/SchemaForm.tsx'
import { useSchemaFormState } from '../../../components/form/schemaFormState.ts'
import { useSchemaForm, type SchemaFormApi } from '../../../components/form/useSchemaForm.ts'
import { useNotifySaved } from '../../../components/useNotifySaved.ts'
import {
  fleetRegisterQueryKey,
  type VersionedFleetRegister,
} from '../../../lib/useFleetRegister.ts'
import {
  useAddDepot,
  useChangeDepot,
  type Depot,
  type DepotChange,
  type DepotDetails,
} from './depotQueries.ts'
import classes from './DepotForm.module.css'

/**
 * The decimals a coordinate takes: seven, a centimetre or so, which is what OpenStreetMap gives and
 * so what a dispatcher pastes.
 */
const COORDINATE_DECIMALS = 7

/**
 * A latitude and a longitude as a map site copies them, such as `31.2586832, 34.7976453` or
 * `31.2586832° N, 34.7976453° E`. Each has a decimal point, so `31,25`, one number with a decimal
 * comma, is not read as a pair.
 */
const COPIED_LOCATION =
  /^\s*\(?(\d{1,2}\.\d+)°?\s*N?(?:\s*[,;]\s*|\s+)(\d{1,3}\.\d+)°?\s*E?\)?\s*$/i

/** The invisible direction marks that text copied from a right-to-left page may carry. */
const DIRECTION_MARKS = /[\u200e\u200f\u202a-\u202e\u2066-\u2069]/g

/** The form for a new depot. */
const EMPTY: DepotFormValues = {
  name: '',
  location: { latitude: null, longitude: null },
  hours: { start: '', end: '' },
}

/** A stored depot as the form holds it. */
function valuesOf({ name, location, hours }: Depot): DepotFormValues {
  return {
    name,
    location: { latitude: location?.latitude ?? null, longitude: location?.longitude ?? null },
    hours: { start: hours?.opens ?? '', end: hours?.closes ?? '' },
  }
}

/**
 * The refusal the core names no field for, which belongs on one all the same. A refused name names
 * its own field (ADR-215), so it needs no entry.
 */
const fieldFor: FieldFor<DepotFormValues> = (code) =>
  code === 'INVALID_DEPOT_HOURS' ? 'hours' : undefined

/** What the add form and the change form both take. */
interface DepotFormProps {
  /**
   * Reads the register again, and gives it, or nothing when the read failed. The page shows a failed
   * read itself.
   */
  readonly onReread: () => Promise<VersionedFleetRegister | undefined>
  /** Called when the form is done with: the depot is saved, or the dispatcher cancelled. */
  readonly onClose: () => void
}

/** What the add form takes beside {@link DepotFormProps}. */
export interface AddDepotFormProps extends DepotFormProps {
  /** The register's `ETag` as the form opens, `null` before its first depot. */
  readonly etag: string | null
}

/**
 * The form that adds a depot (FR-04, FR-129). It sends the register's version as it was when the
 * form opened, so a second save of a depot whose answer was lost is refused as stale (BR-76). As
 * every form that creates a record, it doesn't offer to send again after a failure that may have
 * stored it (ADR-222). Reload takes the register's new version and keeps what was typed, so a save
 * after it stores the depot, even one stored already: the refusal asks the dispatcher to look for it
 * in the list first.
 */
export function AddDepotForm({ etag, onReread, onClose }: AddDepotFormProps) {
  const { t } = useTranslation('fleet')
  const [version, setVersion] = useState(etag)
  const form = useSchemaForm(depotSchema, { defaultValues: EMPTY })
  const save = useAddDepot()
  const storing = useStoring(onClose)

  return (
    <DepotFields
      title={t('depotForm.addTitle')}
      form={form}
      save={save}
      operation="create"
      onSubmit={(depot) => storing(depot, () => save.mutateAsync({ body: depot, etag: version }))}
      onReload={async () => {
        const reread = await onReread()
        if (reread === undefined) {
          return false
        }
        setVersion(reread.etag)
        return true
      }}
      onCancel={onClose}
    />
  )
}

/** What the change form takes beside {@link DepotFormProps}. */
export interface ChangeDepotFormProps extends DepotFormProps {
  /** The depot as the form opens. */
  readonly depot: Depot
  /** The register's `ETag` the depot was read with. */
  readonly etag: string
}

/** The depot the form's values are compared with, and the version a save of them sends. */
interface Basis {
  readonly depot: Depot
  readonly etag: string
  /** Whether the last save stored the name and location, and then failed on the hours. */
  readonly isPartlySaved: boolean
}

/**
 * The form that changes a depot's name, location and opening hours (FR-04, FR-129, FR-130). It
 * sends only what differs from the depot as the form opened on it, at the version it opened with,
 * so someone else's change in between is refused rather than overwritten (BR-76). A read of the
 * register in the background changes neither. Reload does: it shows the depot as it is now, for the
 * dispatcher to change again, and closes the form when the depot is no longer in use.
 */
export function ChangeDepotForm({ depot, etag, onReread, onClose }: ChangeDepotFormProps) {
  const { t } = useTranslation('fleet')
  const [basis, setBasis] = useState<Basis>({ depot, etag, isPartlySaved: false })
  const form = useSchemaForm(depotSchema, { defaultValues: valuesOf(depot) })
  const save = useChangeDepot((details, newEtag) => {
    setBasis((current) => ({
      depot: { ...current.depot, name: details.name, location: details.location },
      etag: newEtag,
      isPartlySaved: true,
    }))
  })
  const storing = useStoring(onClose)

  return (
    <DepotFields
      title={
        <Trans
          t={t}
          i18nKey="depotForm.changeTitle"
          values={{ name: basis.depot.name }}
          components={{ name: <bdi /> }}
        />
      }
      form={form}
      save={save}
      operation="write"
      onSubmit={async (values) => {
        // After a save that failed, the depot may no longer be what the form compares with: its answer
        // may be all that was lost. Values that match it are sent all the same, so the core refuses
        // them as stale if they no longer do, rather than the form closing as if they were stored.
        const change =
          changeOf(basis.depot, values) ??
          (save.error === null ? undefined : { depotId: depot.depotId, details: detailsOf(values) })
        if (change === undefined) {
          onClose()
          return
        }
        if (change.details !== undefined) {
          // This save sends the name and location again, so what an earlier one stored of them no
          // longer says what is stored now.
          setBasis((current) => ({ ...current, isPartlySaved: false }))
        }
        await storing(values, () => save.mutateAsync({ body: change, etag: basis.etag }))
      }}
      onReload={async () => {
        const reread = await onReread()
        if (reread === undefined) {
          return false
        }
        const current = reread.register.depots.find(({ depotId }) => depotId === depot.depotId)
        if (current?.active !== true || reread.etag === null) {
          onClose()
          return true
        }
        setBasis({ depot: current, etag: reread.etag, isPartlySaved: false })
        form.reset(valuesOf(current))
        return true
      }}
      onCancel={onClose}
    >
      {basis.isPartlySaved && save.error !== null && (
        <Text size="sm" role="status">
          {t('depotForm.partlySaved')}
        </Text>
      )}
    </DepotFields>
  )
}

/** The name and location the form holds, which one request saves. */
function detailsOf({ name, location }: ParsedDepot): DepotDetails {
  return { name, location }
}

/** What the values change of the depot, or nothing when they are the depot's own. */
function changeOf(depot: Depot, values: ParsedDepot): DepotChange | undefined {
  const { depotId } = depot
  const isSameDetails =
    values.name === depot.name &&
    values.location?.latitude === depot.location?.latitude &&
    values.location?.longitude === depot.location?.longitude
  const isSameHours =
    values.hours?.opens === depot.hours?.opens && values.hours?.closes === depot.hours?.closes
  const details = detailsOf(values)
  const hours = { hours: values.hours }
  if (isSameDetails) {
    return isSameHours ? undefined : { depotId, hours }
  }
  return isSameHours ? { depotId, details } : { depotId, details, hours }
}

/**
 * Sends a save, then has the register read again whatever came of it. Once a depot is stored the
 * form stays busy until that read ends, so the next form opens with the new version; then it says
 * the depot is saved, and closes.
 */
function useStoring(onClose: () => void) {
  const { t } = useTranslation('fleet')
  const queryClient = useQueryClient()
  const notifySaved = useNotifySaved()
  const rereadRegister = () => queryClient.invalidateQueries({ queryKey: fleetRegisterQueryKey })

  return async (depot: ParsedDepot, send: () => Promise<unknown>) => {
    try {
      await send()
    } catch (error) {
      // Not waited for: the form shows the failure at once.
      void rereadRegister()
      throw error
    }
    await rereadRegister()
    notifySaved({
      text: t(depot.location === undefined ? 'depotForm.savedWithoutLocation' : 'depotForm.saved'),
    })
    onClose()
  }
}

/** The card of either form: its heading, a depot's fields, and the save and cancel buttons. */
function DepotFields({
  title,
  form,
  save,
  operation,
  onSubmit,
  onReload,
  onCancel,
  children,
}: {
  /** The card's heading: a change form's names the depot as the form holds it. */
  readonly title: ReactNode
  readonly form: SchemaFormApi<typeof depotSchema>
  readonly save: FormSave
  readonly operation: 'create' | 'write'
  readonly onSubmit: (depot: ParsedDepot) => Promise<void>
  /** Reads the depot again, and says whether it could. */
  readonly onReload: () => Promise<boolean>
  readonly onCancel: () => void
  /** What the form says above its fields. */
  readonly children?: ReactNode
}) {
  const { t } = useTranslation('fleet')
  const { control, setFocus } = form
  const titleId = useId()
  const [reloading, setReloading] = useState<'no' | 'underway' | 'failed'>('no')
  useEffect(() => {
    setFocus('name')
  }, [setFocus])

  // The refusal stays, and the fields are locked, until the register is read: an edit made meanwhile
  // would be lost, and a read that failed would leave the form with nothing to say.
  const reload = async () => {
    if (reloading === 'underway') {
      return
    }
    setReloading('underway')
    const isReread = await onReload()
    setReloading(isReread ? 'no' : 'failed')
    if (isReread) {
      save.reset()
      // The button that was pressed goes with the refusal.
      setFocus('name')
    }
  }

  return (
    <Card aria-labelledby={titleId}>
      <Stack gap="md">
        <h2 id={titleId} className={classes.heading}>
          {title}
        </h2>
        <div className={classes.form}>
          <SchemaForm
            form={form}
            schema={depotSchema}
            save={{
              isPending: save.isPending || reloading === 'underway',
              error: save.error,
              reset: () => undefined,
            }}
            fieldFor={fieldFor}
            operation={operation}
            onSubmit={(depot) => {
              // A failure of this save is its own, not the last reload's.
              setReloading('no')
              return onSubmit(depot)
            }}
            onReload={() => void reload()}
          >
            {reloading !== 'no' && save.error !== null && (
              <Text size="sm" role="status">
                {t(reloading === 'failed' ? 'depotForm.reloadFailed' : 'depots.loading')}
              </Text>
            )}
            {children}
            <TextField control={control} name="name" label={t('depotForm.name')} required />
            <LocationFields form={form} />
            <TimeWindowField
              control={control}
              name="hours"
              legend={t('depotForm.hours')}
              description={t('depotForm.hoursHint')}
            />
            <Group gap="sm">
              <SaveButton>{t('depotForm.save')}</SaveButton>
              <CancelButton onCancel={onCancel} />
            </Group>
          </SchemaForm>
        </div>
      </Stack>
    </Card>
  )
}

/**
 * The two coordinates of a depot's location. A location copied from a map site, pasted into either
 * box, fills both.
 */
function LocationFields({ form }: { readonly form: SchemaFormApi<typeof depotSchema> }) {
  const { t } = useTranslation('fleet')
  const { control, setValue } = form
  const { pending } = useSchemaFormState()
  const { latitude, longitude } = useWatch({ control, name: 'location' })
  // Read while rendering: React Hook Form keeps up to date only what a render has read.
  const { isSubmitted } = useFormState({ control })

  const pasteLocation = (event: ClipboardEvent) => {
    const text = event.clipboardData.getData('text').replace(DIRECTION_MARKS, '')
    const copied = COPIED_LOCATION.exec(text)
    if (copied === null || pending) {
      return
    }
    // Before the box's own paste, which would run the two numbers together as one.
    event.preventDefault()
    event.stopPropagation()
    const [copiedLatitude, copiedLongitude] = copied
      .slice(1)
      .map((degrees) => Number(Number(degrees).toFixed(COORDINATE_DECIMALS)))
    const shouldValidate = isSubmitted
    setValue('location.latitude', copiedLatitude, { shouldValidate })
    setValue('location.longitude', copiedLongitude, { shouldValidate })
  }

  return (
    <Stack gap="md" onPasteCapture={pasteLocation}>
      <NumberField
        control={control}
        name="location.latitude"
        label={t('depotForm.latitude')}
        description={t('depotForm.latitudeHint')}
        decimals={COORDINATE_DECIMALS}
        arrowKeysStep={false}
        commaIsDecimalPoint
        rechecks="location.longitude"
      />
      <NumberField
        control={control}
        name="location.longitude"
        label={t('depotForm.longitude')}
        description={t('depotForm.longitudeHint')}
        decimals={COORDINATE_DECIMALS}
        arrowKeysStep={false}
        commaIsDecimalPoint
        rechecks="location.latitude"
      />
      {(latitude ?? longitude ?? null) === null && (
        // A depot may be saved so (FR-197): it warns, and refuses nothing.
        <Alert color="yellow" role="status">
          {t('depotForm.withoutLocation')}
        </Alert>
      )}
    </Stack>
  )
}

/**
 * Closes the form with nothing sent. It waits while a save is on its way, which it can't stop, and
 * while Reload reads the depot again.
 */
function CancelButton({ onCancel }: { readonly onCancel: () => void }) {
  const { t } = useTranslation('fleet')
  const { pending } = useSchemaFormState()
  return (
    <Button variant="default" disabled={pending} onClick={onCancel}>
      {t('depotForm.cancel')}
    </Button>
  )
}
