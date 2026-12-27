import { Alert, Button, FileInput, Group, Loader, Stack, Text } from '@mantine/core'
import { useQueryClient } from '@tanstack/react-query'
import { useEffect, useRef, useState, type ReactNode } from 'react'
import { useTranslation } from 'react-i18next'
import { ProblemMessage } from '../../../components/ProblemMessage.tsx'
import { useLanguage } from '../../../components/useLanguage.ts'
import { RequestError } from '../../../lib/problems.ts'
import { shownFileRefusal } from './fileRefusal.ts'
import {
  BODY_TOO_LARGE,
  FileChangedError,
  keepOrderImport,
  MAX_FILE_BYTES,
  useImportCallPending,
  useImportCallSent,
  useUploadOrderFile,
} from './orderImport.ts'

/** What the Alpha reads: a CSV file saved as UTF-8 (TS §6, *Imports*). */
const ACCEPTED = '.csv,text/csv'

/** What the screen does with an uploaded file. */
export interface UploadStepProps {
  /** Called once the core has previewed the file, with the import's ID and the file's name. */
  readonly onUploaded: (importId: string, fileName: string) => void
  /**
   * Whether a preview already shows: the button then offers another file, and a failure says the
   * rows on screen are still the earlier file's.
   */
  readonly replacing?: boolean
  /** What sits beside the upload button, such as the preview's *Discard*. */
  readonly beside?: ReactNode
}

/**
 * Chooses an orders file and uploads it to be checked (FR-10, FR-203). A file over 5 MB is refused
 * as it is chosen, with the text the core's own refusal gets, and never sent (NFR-37); the core
 * still checks. The core decides everything else, the number of rows included (NFR-287). While the
 * file is on its way the step says so and the button waits, since checking 200 rows may take up to
 * 10 seconds (NFR-60).
 *
 * After every choice the box is emptied, so choosing the same file again, once fixed, is a change:
 * a browser fires none for the path already in it. A file that changed on disk after it was chosen
 * is read before it is sent, since the browser refuses to send it and `fetch` would call that a lost
 * connection; the step asks for it to be chosen again.
 *
 * A file the core refuses shows its reason and what to do next, in words (NFR-144, ADR-043), and
 * takes the focus, as a preview's heading does, so a screen reader hears the answer (NFR-46). A
 * failed upload is offered again: it can only store another preview, which imports nothing and
 * expires within the hour, so it is told as a read's failure is.
 */
export function UploadStep({ onUploaded, replacing = false, beside }: UploadStepProps) {
  const { t } = useTranslation('orders')
  const language = useLanguage()
  const queryClient = useQueryClient()
  const [file, setFile] = useState<File | null>(null)
  const emptyBox = useRef<() => void>(null)
  const upload = useUploadOrderFile()
  const callPending = useImportCallPending()
  const callSent = useImportCallSent()
  const changed = upload.error instanceof FileChangedError
  const answerShown = useRef<HTMLDivElement>(null)
  const tooLarge = file !== null && file.size > MAX_FILE_BYTES
  const failure = upload.error instanceof RequestError ? upload.error.failure : undefined
  const refusedAsTooLarge = failure?.kind === 'refused' && failure.problem.code === BODY_TOO_LARGE

  useEffect(() => {
    if (failure !== undefined || changed) {
      answerShown.current?.focus()
    }
  }, [failure, changed])

  const send = () => {
    if (file === null || tooLarge || callSent()) {
      return
    }
    const { name } = file
    upload.mutate(file, {
      onSuccess: (answer) => {
        setFile(null)
        onUploaded(keepOrderImport(queryClient, answer), name)
      },
      onError: (error) => {
        // A refused file must be fixed, and a changed one chosen again, before it is sent; a lost
        // connection keeps it, for Try again.
        if (
          error instanceof FileChangedError ||
          (error instanceof RequestError && error.failure.kind === 'refused')
        ) {
          setFile(null)
        }
      },
    })
  }

  return (
    <Stack gap="sm">
      <FileInput
        label={t('importScreen.upload.label')}
        description={t('importScreen.upload.hint')}
        placeholder={t('importScreen.upload.placeholder')}
        accept={ACCEPTED}
        disabled={callPending}
        value={file}
        resetRef={emptyBox}
        onChange={(chosen) => {
          setFile(chosen)
          upload.reset()
          // The state holds the file, so the box can be empty: a browser tells of no change when the
          // path already in it is chosen again.
          emptyBox.current?.()
        }}
      />
      {replacing && (tooLarge || failure !== undefined || changed) && (
        <Text size="sm">{t('importScreen.upload.stillShown')}</Text>
      )}
      {(tooLarge || refusedAsTooLarge) && (
        <Alert
          ref={refusedAsTooLarge ? answerShown : undefined}
          tabIndex={-1}
          color="red"
          title={t('importScreen.tooLarge.text')}
        >
          <Text size="sm">{t('importScreen.tooLarge.nextStep')}</Text>
        </Alert>
      )}
      {changed && (
        <Alert
          ref={answerShown}
          tabIndex={-1}
          color="red"
          title={t('importScreen.upload.changed.text')}
        >
          <Text size="sm">{t('importScreen.upload.changed.nextStep')}</Text>
        </Alert>
      )}
      {failure !== undefined && !refusedAsTooLarge && (
        <ProblemMessage
          ref={answerShown}
          operation="read"
          failure={shownFileRefusal(failure, t, language)}
          onRetry={send}
        />
      )}
      <Group>
        <Button
          variant={replacing ? 'default' : 'filled'}
          onClick={send}
          disabled={file === null || tooLarge || (callPending && !upload.isPending)}
          loading={upload.isPending}
        >
          {replacing ? t('importScreen.upload.another') : t('importScreen.upload.send')}
        </Button>
        {beside}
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
