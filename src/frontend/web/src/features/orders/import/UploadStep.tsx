import { Alert, Button, Group, Input, Loader, Stack, Text } from '@mantine/core'
import type { TFunction } from 'i18next'
import { useId, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { ProblemMessage } from '../../../components/ProblemMessage.tsx'
import { bodyOf } from '../../../lib/coreCalls.ts'
import { RequestError, type RequestFailure } from '../../../lib/problems.ts'
import { BODY_TOO_LARGE, MAX_FILE_BYTES, useUploadOrderFile } from './orderImport.ts'
import { isImportColumn } from './rowErrorText.ts'
import classes from './UploadStep.module.css'

/** What the Alpha reads: a CSV file saved as UTF-8 (TS §6, *Imports*). */
const ACCEPTED = '.csv,text/csv'

/**
 * A refused file's failure, with the column its params name by key, such as `WEIGHT_KG`, given as
 * the column's label, which the problem's text shows in its place (NFR-19).
 */
function withColumnLabel(failure: RequestFailure, t: TFunction<'orders'>): RequestFailure {
  if (failure.kind !== 'refused') {
    return failure
  }
  const { column } = failure.problem.params
  if (!isImportColumn(column)) {
    return failure
  }
  const params = { ...failure.problem.params, column: t(`importColumns.${column}`) }
  return { ...failure, problem: { ...failure.problem, params } }
}

/** What the screen does with an uploaded file. */
export interface UploadStepProps {
  /** Called once the core has previewed the file, with the import's ID and the file's name. */
  readonly onUploaded: (importId: string, fileName: string) => void
  /** The button's text: the first upload's, or another file's once a preview shows. */
  readonly sendLabel?: string
}

/**
 * Chooses an orders file and uploads it to be checked (FR-10, FR-203). A file over 5 MB is refused
 * as it is chosen, with the text the core's own refusal gets, and never sent (NFR-37); the core
 * still checks. The core decides everything else, the number of rows included (NFR-287). While the
 * file is on its way the step says so and the button waits, since checking 200 rows may take up to
 * 10 seconds (NFR-60).
 *
 * A file the core refuses shows its reason and what to do next, in words (NFR-144, ADR-043). A
 * failed upload is offered again: it can only store another preview, which imports nothing and
 * expires within the hour, so it is told as a read's failure is.
 */
export function UploadStep({ onUploaded, sendLabel }: UploadStepProps) {
  const { t } = useTranslation('orders')
  const inputId = useId()
  const [file, setFile] = useState<File>()
  const upload = useUploadOrderFile()
  const tooLarge = file !== undefined && file.size > MAX_FILE_BYTES
  const failure = upload.error instanceof RequestError ? upload.error.failure : undefined
  const refusedAsTooLarge = failure?.kind === 'refused' && failure.problem.code === BODY_TOO_LARGE

  const send = () => {
    if (file === undefined || tooLarge) {
      return
    }
    upload.mutate(file, {
      onSuccess: (answer) => onUploaded(bodyOf(answer).importId, file.name),
    })
  }

  return (
    <Stack gap="sm">
      <Input.Wrapper
        id={inputId}
        label={t('importScreen.upload.label')}
        description={t('importScreen.upload.hint')}
      >
        <input
          id={inputId}
          className={classes.file}
          type="file"
          accept={ACCEPTED}
          disabled={upload.isPending}
          aria-describedby={`${inputId}-description`}
          onChange={(event) => {
            setFile(event.currentTarget.files?.[0])
            upload.reset()
          }}
        />
      </Input.Wrapper>
      {(tooLarge || refusedAsTooLarge) && (
        <Alert color="red" title={t('importScreen.tooLarge.text')}>
          <Text size="sm">{t('importScreen.tooLarge.nextStep')}</Text>
        </Alert>
      )}
      {failure !== undefined && !refusedAsTooLarge && (
        <ProblemMessage operation="read" failure={withColumnLabel(failure, t)} onRetry={send} />
      )}
      <Group>
        <Button onClick={send} disabled={file === undefined || tooLarge} loading={upload.isPending}>
          {sendLabel ?? t('importScreen.upload.send')}
        </Button>
        {upload.isPending && (
          <Group gap="xs" role="status">
            <Loader size="xs" />
            <Text size="sm">{t('importScreen.upload.sending')}</Text>
          </Group>
        )}
      </Group>
    </Stack>
  )
}
