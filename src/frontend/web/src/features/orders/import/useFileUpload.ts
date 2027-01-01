import { useQueryClient } from '@tanstack/react-query'
import { useEffect, useRef, useState, type RefObject } from 'react'
import { RequestError, type RequestFailure } from '../../../lib/problems.ts'
import {
  FileChangedError,
  keepOrderImport,
  MAX_FILE_BYTES,
  useImportCallSent,
  useUploadOrderFile,
} from './orderImport.ts'

/** The chosen file and its upload, as the step that shows them needs them. */
export interface FileUpload {
  /** The file chosen and not yet previewed, `null` when none is. */
  readonly file: File | null
  /** Whether the chosen file is over 5 MB, so it is never sent (NFR-37). */
  readonly isTooLarge: boolean
  readonly isPending: boolean
  /** How the last upload failed at the core, or on the way to it. */
  readonly failure: RequestFailure | undefined
  /** Whether the browser refused to send the file, since it changed after it was chosen. */
  readonly hasChanged: boolean
  /** Chooses a file, or none, and forgets the last upload's answer. */
  readonly chooseFile: (file: File | null) => void
  /** Uploads the chosen file, unless it is too large or an import's call is on its way. */
  readonly uploadFile: () => void
  /** The element that says why an upload failed, which takes the focus as the answer arrives. */
  readonly answerShown: RefObject<HTMLDivElement | null>
}

/**
 * The file a dispatcher chooses and its upload (FR-10, FR-203), kept by the screen rather than by
 * its step: the step moves as a preview arrives or ends, and a refusal that came just before would
 * go with it unread. A failure takes the focus once, as it arrives, and not as the step that shows
 * it is drawn anew.
 *
 * The file and its rows are personal data, so an upload is forgotten as soon as its preview is
 * kept, and everything else once the component that calls this is gone (NFR-230).
 *
 * @param onUploaded called once the core has previewed the file, with the import's ID and the
 *   file's name
 */
export function useFileUpload(
  onUploaded: (importId: string, fileName: string) => void,
): FileUpload {
  const queryClient = useQueryClient()
  const [file, setFile] = useState<File | null>(null)
  const upload = useUploadOrderFile()
  const callSent = useImportCallSent()
  const answerShown = useRef<HTMLDivElement>(null)
  const isTooLarge = file !== null && file.size > MAX_FILE_BYTES
  const failure = upload.error instanceof RequestError ? upload.error.failure : undefined
  const hasChanged = upload.error instanceof FileChangedError

  useEffect(() => {
    if (failure !== undefined || hasChanged) {
      answerShown.current?.focus()
    }
  }, [failure, hasChanged])

  const chooseFile = (chosen: File | null) => {
    setFile(chosen)
    upload.reset()
  }

  const uploadFile = () => {
    if (file === null || isTooLarge || callSent()) {
      return
    }
    const { name } = file
    upload.mutate(file, {
      onSuccess: (answer) => {
        chooseFile(null)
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

  return {
    file,
    isTooLarge,
    isPending: upload.isPending,
    failure,
    hasChanged,
    chooseFile,
    uploadFile,
    answerShown,
  }
}
