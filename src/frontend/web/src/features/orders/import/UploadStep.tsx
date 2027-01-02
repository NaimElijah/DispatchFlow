import { Alert, Button, FileInput, Group, Loader, Stack, Text } from '@mantine/core'
import { useRef, type ReactNode } from 'react'
import { useTranslation } from 'react-i18next'
import { ProblemMessage } from '../../../components/ProblemMessage.tsx'
import { useLanguage } from '../../../components/useLanguage.ts'
import { formatFileRefusal } from './fileRefusal.ts'
import { BODY_TOO_LARGE, useImportCallPending } from './orderImport.ts'
import type { FileUpload } from './useFileUpload.ts'

/** What the Alpha reads: a CSV file saved as UTF-8 (TS §6, *Imports*). */
const ACCEPTED = '.csv,text/csv'

/** The upload the step shows, and where it stands on the screen. */
export interface UploadStepProps {
  /** The chosen file and its upload, which the screen keeps as the step moves. */
  readonly upload: FileUpload
  /** Whether another file's import is on the screen: the button then offers another file. */
  readonly replacing?: boolean
  /**
   * Whether rows of that import show, by default what `replacing` says: a failure then says that they
   * are still the earlier file's. A dispatcher back on the screen may find its result alone.
   */
  readonly areRowsShown?: boolean
  /**
   * Whether nothing can be chosen or sent for now, since the orders may be in already: a
   * confirmation got no answer, or what became of the preview isn't known. Nothing would catch a
   * second copy of an order without a reference (ADR-172). What was chosen before stays.
   */
  readonly isHeld?: boolean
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
 * a browser fires none for the path already in it. The file's first byte is read before it is sent:
 * a browser refuses to send one that changed on disk after it was chosen, and `fetch` would call
 * that a lost connection. The step then asks for it to be chosen again.
 *
 * A file the core refuses shows its reason and what to do next, in words (NFR-144, ADR-043), and
 * takes the focus, as a preview's heading does, so a screen reader hears the answer (NFR-46). A
 * failed upload that wasn't refused is offered again: it can only store another preview, which
 * imports nothing and expires within the hour, so it is told as a read's failure is. While the
 * upload is held, the box, the button and that Try again wait: the screen's own message says why.
 */
export function UploadStep({
  upload,
  replacing = false,
  areRowsShown = replacing,
  isHeld = false,
  beside,
}: UploadStepProps) {
  const { t } = useTranslation('orders')
  const language = useLanguage()
  const emptyBox = useRef<() => void>(null)
  const callPending = useImportCallPending()
  const { file, isTooLarge, isPending, failure, hasChanged, chooseFile, uploadFile, answerShown } =
    upload
  const refusedAsTooLarge = failure?.kind === 'refused' && failure.problem.code === BODY_TOO_LARGE

  return (
    <Stack gap="sm">
      <FileInput
        label={t('importScreen.upload.label')}
        description={t('importScreen.upload.hint')}
        placeholder={t('importScreen.upload.placeholder')}
        accept={ACCEPTED}
        disabled={callPending || isHeld}
        value={file}
        resetRef={emptyBox}
        onChange={(chosen) => {
          chooseFile(chosen)
          // The state holds the file, so the box can be empty: a browser tells of no change when the
          // path already in it is chosen again.
          emptyBox.current?.()
        }}
      />
      {areRowsShown && (isTooLarge || failure !== undefined || hasChanged) && (
        <Text size="sm">{t('importScreen.upload.stillShown')}</Text>
      )}
      {(isTooLarge || refusedAsTooLarge) && (
        <Alert
          ref={refusedAsTooLarge ? answerShown : undefined}
          tabIndex={-1}
          color="red"
          title={t('importScreen.tooLarge.text')}
        >
          <Text size="sm">{t('importScreen.tooLarge.nextStep')}</Text>
        </Alert>
      )}
      {hasChanged && (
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
          failure={formatFileRefusal(failure, t, language)}
          onRetry={isHeld ? undefined : uploadFile}
        />
      )}
      <Group>
        <Button
          variant={replacing ? 'default' : 'filled'}
          onClick={uploadFile}
          disabled={file === null || isTooLarge || isHeld || (callPending && !isPending)}
          loading={isPending}
        >
          {replacing ? t('importScreen.upload.another') : t('importScreen.upload.send')}
        </Button>
        {beside}
        {isPending && (
          <Group gap="xs" role="status">
            <Loader size="xs" />
            <Text size="sm">{t('importScreen.upload.sending')}</Text>
          </Group>
        )}
      </Group>
    </Stack>
  )
}
