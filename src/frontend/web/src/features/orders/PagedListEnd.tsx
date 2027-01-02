import { Button, Group, Loader, Text } from '@mantine/core'
import { useDidUpdate } from '@mantine/hooks'
import { useRef } from 'react'
import { useTranslation } from 'react-i18next'
import { ProblemMessage } from '../../components/ProblemMessage.tsx'
import { RequestError } from '../../lib/problems.ts'

/** The fields of a paged query that its list's end reads, as `useInfiniteQuery` answers them. */
export interface PagedQuery {
  /** Whether more pages follow the ones read. */
  readonly hasNextPage: boolean
  /** Whether the next page is being read. */
  readonly isFetchingNextPage: boolean
  /** Whether the last read of a next page failed. */
  readonly isFetchNextPageError: boolean
  /** Why the last read failed, if it did. */
  readonly error: Error | null
  /** Reads the page after the ones read. */
  readonly fetchNextPage: () => Promise<unknown>
}

/** What the end of a paged list takes. */
export interface PagedListEndProps {
  /** The paged query, which this reads on from. */
  readonly pages: PagedQuery
  /** How many rows the list shows, in words, already translated: it takes the focus at the end. */
  readonly countText: string
}

/**
 * The end of a list read a page at a time (ADR-235): how many rows it shows, and *Show more* while
 * more follow. A page that couldn't be read says so here, where the dispatcher asked for it, and
 * *Show more* asks for it again.
 *
 * The button stays focusable while a page loads, as `SaveButton` does. After the last page it goes,
 * and the count takes the focus it would leave on nothing (WCAG 2.4.3, NFR-46), without scrolling
 * past the rows just added.
 */
export function PagedListEnd({ pages, countText }: PagedListEndProps) {
  const { t } = useTranslation('orders')
  const count = useRef<HTMLParagraphElement>(null)
  const showMore = useRef<HTMLButtonElement>(null)
  const { hasNextPage, isFetchingNextPage, isFetchNextPageError, error } = pages

  useDidUpdate(() => {
    if (!hasNextPage && document.activeElement === document.body) {
      count.current?.focus({ preventScroll: true })
    }
  }, [hasNextPage])

  useDidUpdate(() => {
    // The message pushes the button down, and off the screen if it stood at the screen's bottom.
    if (isFetchNextPageError && document.activeElement === showMore.current) {
      showMore.current?.scrollIntoView({ block: 'center' })
    }
  }, [isFetchNextPageError])

  const showNextPage = () => {
    if (!isFetchingNextPage) {
      void pages.fetchNextPage()
    }
  }

  return (
    <>
      {isFetchNextPageError && error instanceof RequestError && (
        <ProblemMessage
          operation="read"
          failure={error.failure}
          onRetry={() => {
            // Try again goes once the page is read, so the focus moves to the button that stays.
            showMore.current?.focus()
            showNextPage()
          }}
        />
      )}
      <Group>
        {hasNextPage && (
          <Button
            ref={showMore}
            variant="default"
            aria-busy={isFetchingNextPage}
            leftSection={isFetchingNextPage ? <Loader size="xs" color="brand" /> : undefined}
            onClick={showNextPage}
          >
            {t('pagedList.showMore')}
          </Button>
        )}
        <Text ref={count} tabIndex={-1} role="status" size="sm">
          {countText}
        </Text>
      </Group>
    </>
  )
}
