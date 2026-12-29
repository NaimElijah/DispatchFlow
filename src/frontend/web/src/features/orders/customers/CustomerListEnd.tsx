import { Button, Group, Loader, Text } from '@mantine/core'
import { useDidUpdate } from '@mantine/hooks'
import { useRef } from 'react'
import { useTranslation } from 'react-i18next'
import { ProblemMessage } from '../../../components/ProblemMessage.tsx'
import { RequestError } from '../../../lib/problems.ts'
import type { useCustomerPages } from './listCustomers.ts'

/** What stands under the list of customers. */
export interface CustomerListEndProps {
  /** The pages read so far, which this reads on from. */
  readonly pages: ReturnType<typeof useCustomerPages>
  /** How many customers the list shows, at least one. */
  readonly listedCount: number
}

/**
 * The end of the list of customers: how many it shows, and *Show more* while more follow. A page
 * that couldn't be read says so here, where the dispatcher asked for it, and is asked for again.
 *
 * The button stays focusable while a page loads, as `SaveButton` does. After the last page it goes,
 * and the count takes the focus it would leave on nothing (WCAG 2.4.3, NFR-46), without scrolling
 * past the customers just added.
 */
export function CustomerListEnd({ pages, listedCount }: CustomerListEndProps) {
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
    // The message pushes the button down, off the screen when it stood at its end.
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
            {t('customerList.showMore')}
          </Button>
        )}
        <Text ref={count} tabIndex={-1} role="status" size="sm">
          {t(hasNextPage ? 'customerList.listedSoFar' : 'customerList.allListed', {
            count: listedCount,
          })}
        </Text>
      </Group>
    </>
  )
}
