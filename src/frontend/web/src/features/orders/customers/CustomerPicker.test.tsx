import type { components } from '@dispatchflow/api-client'
import { choice, z } from '@dispatchflow/schemas'
import { act, fireEvent, screen, waitFor, within } from '@testing-library/react'
import { userEvent } from '@testing-library/user-event'
import { http, HttpResponse } from 'msw/http'
import { useState, type ReactNode } from 'react'
import { describe, expect, onTestFinished, test, vi } from 'vitest'
import { SaveButton } from '../../../components/form/SaveButton.tsx'
import { SchemaForm } from '../../../components/form/SchemaForm.tsx'
import { useSchemaForm } from '../../../components/form/useSchemaForm.ts'
import { renderApp } from '../../../test/renderApp.tsx'
import { renderComponent } from '../../../test/renderComponent.tsx'
import { server } from '../../../test/server.ts'
import { CustomerPicker } from './CustomerPicker.tsx'
import type { CustomerSearchResult, CustomerSummary } from './searchCustomers.ts'

const SEARCH_PATH = '/api/v1/customers/search'

const DANA: CustomerSummary = {
  customerId: '0190a5e2-0000-7000-8000-000000000001',
  name: 'Dana Levi',
  phone: '+972500012345',
  address: 'Herzl 5, Be’er Sheva',
  retired: false,
}

const DAVID: CustomerSummary = {
  customerId: '0190a5e2-0000-7000-8000-000000000002',
  name: 'David Cohen',
  phone: '+972500012346',
  address: 'Rager 12, Be’er Sheva',
  retired: true,
}

const DANIEL: CustomerSummary = {
  customerId: '0190a5e2-0000-7000-8000-000000000003',
  name: 'Daniel Mor',
  phone: '+972500012347',
  address: 'Allenby 7, Haifa',
  retired: false,
}

const NOT_CHOSEN = 'No customer is chosen yet. Choose one from the list.'

const NO_MATCH = 'No customer matches. Check the spelling, or add the customer first.'

/** More than the picker waits after the last key before it searches. */
const LONGER_THAN_THE_PICKER_WAITS_MS = 1000

const pickerSchema = z.object({ customerId: choice })

type User = ReturnType<typeof userEvent.setup>

/** The text a search asks for, which travels in its body and never in the URL (ADR-223). */
async function readSearchText(request: Request): Promise<string> {
  const { text } = (await request.json()) as components['schemas']['SearchCustomersRequest']
  return text
}

/** Answers each search with this result, and records the search texts and limits asked for. */
function answerSearches(
  result: CustomerSearchResult | (() => Response | Promise<Response>),
): unknown[] {
  const searches: unknown[] = []
  server.use(
    http.post(SEARCH_PATH, async ({ request }) => {
      searches.push(await request.json())
      return typeof result === 'function' ? result() : HttpResponse.json(result)
    }),
  )
  return searches
}

/** Lists, for each search, the customers its text names here, and none for any other text. */
function answerSearchesByText(
  customersByText: Readonly<Record<string, readonly CustomerSummary[]>>,
) {
  server.use(
    http.post(SEARCH_PATH, async ({ request }) => {
      const text = await readSearchText(request)
      return HttpResponse.json({ customers: customersByText[text] ?? [], more: false })
    }),
  )
}

/** A promise a test settles when it wants to, such as an answer it holds back. */
function heldPromise() {
  let release = () => undefined as void
  const released = new Promise<void>((resolve) => {
    release = resolve
  })
  return { release, released }
}

/** A failure the core answers with, as `application/problem+json`. */
function problem(status: number, code: string): Response {
  return HttpResponse.json(
    {
      type: 'about:blank',
      title: code,
      status,
      code,
      params: {},
      traceId: '4bf92f3577b34da6a3ce929d0e0e4736',
    },
    { status, headers: { 'Content-Type': 'application/problem+json' } },
  )
}

/**
 * A form of the picker alone, whose save waits for `release` when one is given, and records what
 * it saved.
 */
function PickerForm({
  saved,
  release,
  noMatch,
}: {
  readonly saved: string[]
  readonly release?: Promise<void>
  readonly noMatch?: ReactNode
}) {
  const form = useSchemaForm(pickerSchema, { defaultValues: { customerId: '' } })
  const [save] = useState(() => ({ isPending: false, error: null, reset: () => undefined }))
  return (
    <SchemaForm
      form={form}
      schema={pickerSchema}
      save={save}
      onSubmit={async ({ customerId }) => {
        await release
        saved.push(customerId)
      }}
    >
      <CustomerPicker
        control={form.control}
        name="customerId"
        label="Customer"
        description="Type a name"
        noMatch={noMatch}
        required
      />
      <SaveButton>Save</SaveButton>
    </SchemaForm>
  )
}

/** Matches an accessible description that holds this text: a refusal and its hint make one. */
const containing = (text: string) => (description: string) => description.includes(text)

const picker = () => screen.getByRole('combobox', { name: 'Customer' })

const isListOpen = () => picker().getAttribute('aria-expanded') === 'true'

/** What the box tells a screen reader is highlighted, or nothing. */
const highlightedOption = () =>
  document.getElementById(picker().getAttribute('aria-activedescendant') ?? '')?.textContent

/** Finds a text shown on the screen, and not in the status that tells a screen reader the same. */
const findShown = (text: string) => screen.findByText(text, { ignore: '[role="status"]' })

const pressSave = (user: User) => user.click(screen.getByRole('button', { name: 'Save' }))

async function search(user: User, text: string) {
  await user.type(picker(), text)
}

/**
 * Searches for Dana before anyone has added her, and moves on to the link that offers to: where the
 * focus is while the dispatcher adds her in another tab. `readAgainWith` reads the search again, as
 * coming back to the tab does, and gives it this answer.
 */
async function searchAndFocusAddLink(user: User) {
  let answer = () => HttpResponse.json({ customers: [], more: false }) as Response
  answerSearches(() => answer())
  const saved: string[] = []
  const { i18n, queryClient } = renderComponent(
    <PickerForm saved={saved} noMatch={<a href="/customers/new">Add one</a>} />,
  )
  await search(user, 'Dana')
  const link = await screen.findByRole('link', { name: 'Add one' })
  await user.tab()
  expect(document.activeElement).toBe(link)
  const readAgainWith = async (answerOnReturn: () => Response) => {
    answer = answerOnReturn
    await act(() => queryClient.refetchQueries())
  }
  return { saved, i18n, link, readAgainWith }
}

/**
 * Searches for Dana while the core is down, and moves on to *Try again*: where the focus is while the
 * dispatcher looks at another tab. `readAgainWith` reads the search again, as coming back to the tab
 * does, and gives it this answer; `answerNextWith` only sets the next answer. With `foundNobodyFirst`,
 * the search had an answer before it failed.
 */
async function searchAndFocusTryAgain(user: User, { foundNobodyFirst = false } = {}) {
  const unexpectedError = () => problem(500, 'UNEXPECTED_ERROR')
  let answer: () => Response | Promise<Response> = foundNobodyFirst
    ? () => HttpResponse.json({ customers: [], more: false })
    : unexpectedError
  answerSearches(() => answer())
  const { queryClient } = renderComponent(<PickerForm saved={[]} />)
  const answerNextWith = (nextAnswer: typeof answer) => {
    answer = nextAnswer
  }
  const readAgainWith = async (nextAnswer: typeof answer) => {
    answerNextWith(nextAnswer)
    await act(() => queryClient.refetchQueries())
  }
  await search(user, 'Dana')
  if (foundNobodyFirst) {
    await findShown(NO_MATCH)
    await readAgainWith(unexpectedError)
  }
  const tryAgain = await screen.findByRole('button', { name: 'Try again' })
  await user.tab()
  expect(document.activeElement).toBe(tryAgain)
  return { tryAgain, readAgainWith, answerNextWith }
}

describe('the customer picker', () => {
  test('GivenTypedText_WhenTheCustomerPickerSearches_ThenTheMatchingCustomersAreListed', async () => {
    const user = userEvent.setup()
    const searches = answerSearches({ customers: [DANA], more: false })
    renderComponent(<PickerForm saved={[]} />)

    await search(user, 'Dana')

    // As with a select, jsdom keeps the opening list out of the accessibility tree.
    const name = await screen.findByText('Dana Levi')
    expect(name.tagName).toBe('BDI')
    const option = name.closest('[role="option"]')
    expect(option?.textContent).toContain('050-001-2345')
    expect(option?.textContent).toContain('Herzl 5, Be’er Sheva')
    expect(screen.getByText('050-001-2345').getAttribute('dir')).toBe('ltr')
    // The words are typed with no pause between keys: one search, for the whole text.
    expect(searches).toEqual([{ text: 'Dana', limit: 20 }])
  })

  test('GivenMoreMatchesThanTheLimit_WhenListed_ThenThePickerSaysTheListWasCut', async () => {
    const user = userEvent.setup()
    answerSearches({ customers: [DANA, DAVID], more: true })
    renderComponent(<PickerForm saved={[]} />)

    await search(user, 'D')

    expect(
      await findShown('Only the first 2 matches are shown. Type more to narrow the list.'),
    ).toBeDefined()
  })

  test('GivenNoMoreMatchesThanListed_WhenListed_ThenThePickerSaysNothingWasCut', async () => {
    const user = userEvent.setup()
    answerSearches({ customers: [DANA], more: false })
    renderComponent(<PickerForm saved={[]} />)

    await search(user, 'Dana')

    await screen.findByText('Dana Levi')
    expect(screen.queryByText(/Type more to narrow the list/)).toBeNull()
  })

  test('GivenACustomerChosen_WhenSaved_ThenTheFormHoldsItsIdAndTheBoxItsName', async () => {
    const user = userEvent.setup()
    answerSearches({ customers: [DANA], more: false })
    const saved: string[] = []
    renderComponent(<PickerForm saved={saved} />)
    await search(user, 'Dan')

    await user.click(await screen.findByText('Dana Levi'))
    await user.click(screen.getByRole('button', { name: 'Save' }))

    await waitFor(() => expect(saved).toEqual([DANA.customerId]))
    expect(picker()).toHaveProperty('value', 'Dana Levi')
    // The chosen customer's phone and address describe the box, in place of the hint.
    expect(
      screen.getByRole('combobox', {
        name: 'Customer',
        description: '050-001-2345 · Herzl 5, Be’er Sheva',
      }),
    ).toBeDefined()
  })

  test('GivenACustomerChosen_WhenTheTextIsChangedAndSaved_ThenTheChoiceIsGoneAndTheFormRefusesIt', async () => {
    const user = userEvent.setup()
    answerSearches({ customers: [DANA], more: false })
    const saved: string[] = []
    renderComponent(<PickerForm saved={saved} />)
    await search(user, 'Dan')
    await user.click(await screen.findByText('Dana Levi'))

    await user.type(picker(), '{Backspace}')
    await user.click(screen.getByRole('button', { name: 'Save' }))

    expect(
      await screen.findByRole('combobox', {
        name: 'Customer',
        description: containing(NOT_CHOSEN),
      }),
    ).toBeDefined()
    expect(document.activeElement).toBe(picker())
    expect(saved).toEqual([])
  })

  test('GivenARetiredCustomer_WhenListed_ThenItShowsAsRetiredAndCannotBeChosen', async () => {
    const user = userEvent.setup()
    answerSearches({ customers: [DANA, DAVID], more: false })
    const saved: string[] = []
    renderComponent(<PickerForm saved={saved} />)
    await search(user, 'D')

    const retired = await screen.findByText('Retired: gets no new orders')
    const option = retired.closest('[role="option"]')
    expect(option?.textContent).toContain('David Cohen')
    expect(option?.getAttribute('aria-disabled')).toBe('true')
    await user.click(screen.getByText('David Cohen'))
    await user.click(screen.getByRole('button', { name: 'Save' }))

    expect(
      await screen.findByRole('combobox', {
        name: 'Customer',
        description: containing(NOT_CHOSEN),
      }),
    ).toBeDefined()
    expect(saved).toEqual([])
  })

  test('GivenNoCustomerMatches_WhenSearched_ThenThePickerSaysSoWithTheListClosed', async () => {
    const user = userEvent.setup()
    answerSearches({ customers: [], more: false })
    renderComponent(<PickerForm saved={[]} />)

    await search(user, 'Zzz')

    expect(await findShown(NO_MATCH)).toBeDefined()
    // An open list would cover what stands under the box.
    expect(isListOpen()).toBe(false)
  })

  test('GivenNoCustomerMatches_WhenDownAndEnterArePressed_ThenNobodyIsChosenAndNothingIsSent', async () => {
    const user = userEvent.setup()
    answerSearches({ customers: [], more: false })
    const saved: string[] = []
    renderComponent(<PickerForm saved={saved} />)
    await search(user, 'Zzz')
    await findShown(NO_MATCH)

    // One more key after Enter, so a form it sent would have been refused by now.
    await user.keyboard('{ArrowDown}{Enter}{ArrowDown}')

    expect(isListOpen()).toBe(false)
    expect(picker().getAttribute('aria-invalid')).not.toBe('true')
    expect(picker()).toHaveProperty('value', 'Zzz')
    expect(saved).toEqual([])
  })

  test('GivenTheSearchFails_WhenSearched_ThenThePickerSaysSo', async () => {
    const user = userEvent.setup()
    answerSearches(() => problem(503, 'TRY_AGAIN_LATER'))
    renderComponent(<PickerForm saved={[]} />)

    await search(user, 'Dana')

    const failure = await screen.findByRole('alert')
    expect(failure.textContent).toContain('The server is busy and could not finish this just now.')
    expect(isListOpen()).toBe(false)
  })

  test('GivenAFailedSearch_WhenTryAgainIsPressed_ThenTheMatchesAreListedAndTheBoxHasFocus', async () => {
    const user = userEvent.setup()
    let isDown = true
    answerSearches(() =>
      isDown
        ? problem(500, 'UNEXPECTED_ERROR')
        : HttpResponse.json({ customers: [DANA], more: false }),
    )
    const saved: string[] = []
    renderComponent(<PickerForm saved={saved} />)
    await search(user, 'Dana')
    const failure = await screen.findByRole('alert')
    // A read stores nothing, so the message doesn't say that anything may be saved.
    expect(failure.textContent).toContain('Something went wrong.')
    expect(failure.textContent).not.toContain('saved')
    isDown = false

    await user.click(within(failure).getByRole('button', { name: 'Try again' }))

    await screen.findByText('Dana Levi')
    expect(screen.queryByRole('alert')).toBeNull()
    await waitFor(() => expect(document.activeElement).toBe(picker()))
    expect(isListOpen()).toBe(true)
    await user.keyboard('{ArrowDown}{Enter}')
    await pressSave(user)
    await waitFor(() => expect(saved).toEqual([DANA.customerId]))
  })

  test('GivenASuccessWithNoBody_WhenSearched_ThenItIsABugForTheErrorPageAndNotAFailedSearch', async () => {
    // The thrown read reaches the router's error page, which React reports on the console.
    const errors = vi.spyOn(console, 'error').mockImplementation(() => undefined)
    onTestFinished(() => errors.mockRestore())
    const user = userEvent.setup()
    answerSearches(
      () => new HttpResponse(null, { status: 200, headers: { 'Content-Length': '0' } }),
    )
    renderApp({ path: '/orders/new' })

    await user.type(await screen.findByRole('combobox', { name: 'Customer' }), 'Dana')

    expect(
      await screen.findByRole('heading', { level: 1, name: 'Something went wrong' }),
    ).toBeDefined()
  })

  test('GivenATabPastedIntoTheText_WhenSearched_ThenItIsSentAsASpace', async () => {
    const user = userEvent.setup()
    const searches = answerSearches({ customers: [], more: false })
    renderComponent(<PickerForm saved={[]} />)

    await user.click(picker())
    await user.paste('Dana\tLevi')

    await waitFor(() => expect(searches).toEqual([{ text: 'Dana Levi', limit: 20 }]))
  })

  test('GivenTwoTabsAndMoreThanTheLongestText_WhenPasted_ThenTheSearchSendsWhatTheContractTakes', async () => {
    const user = userEvent.setup()
    const searches = answerSearches({ customers: [], more: false })
    renderComponent(<PickerForm saved={[]} />)
    await user.click(picker())

    await user.paste(`Dana\t\tLevi${'x'.repeat(250)}`)

    // Each tab reads as a space, and the text stops at the address's length: no search answers 400.
    const sent = `Dana  Levi${'x'.repeat(190)}`
    expect(sent).toHaveLength(200)
    await waitFor(() => expect(searches).toEqual([{ text: sent, limit: 20 }]))
  })

  test('GivenATextInTheBox_WhenTabReachesIt_ThenTheListStaysClosedUntilAClick', async () => {
    const user = userEvent.setup()
    answerSearches({ customers: [DANA], more: false })
    renderComponent(<PickerForm saved={[]} />)
    await search(user, 'Dan')
    await screen.findByText('Dana Levi')
    await user.tab()
    expect(isListOpen()).toBe(false)

    // Back to the box from the Save button, as a keyboard user moving through the form would.
    await user.tab({ shift: true })
    expect(document.activeElement).toBe(picker())
    expect(isListOpen()).toBe(false)

    await user.click(picker())
    expect(isListOpen()).toBe(true)
  })

  test('GivenANoMatchOffer_WhenASearchFindsNobody_ThenItShowsUnderTheBoxAndNotBefore', async () => {
    const user = userEvent.setup()
    answerSearchesByText({ Dan: [DANA] })
    renderComponent(<PickerForm saved={[]} noMatch={<button type="button">Add one</button>} />)

    await search(user, 'Dan')
    await findShown('Dana Levi')
    expect(screen.queryByRole('button', { name: 'Add one' })).toBeNull()

    await search(user, 'z')

    expect(await screen.findByRole('button', { name: 'Add one' })).toBeDefined()
    await user.clear(picker())
    await waitFor(() => expect(screen.queryByRole('button', { name: 'Add one' })).toBeNull())
  })

  test('GivenANoMatchOffer_WhenTheNextSearchRunsAndThenFails_ThenNeitherItNorItsWordsShow', async () => {
    const user = userEvent.setup()
    const { release, released } = heldPromise()
    server.use(
      http.post(SEARCH_PATH, async ({ request }) => {
        if ((await readSearchText(request)) === 'Z') {
          return HttpResponse.json({ customers: [], more: false })
        }
        await released
        return problem(500, 'UNEXPECTED_ERROR')
      }),
    )
    renderComponent(<PickerForm saved={[]} noMatch={<button type="button">Add one</button>} />)
    const expectNoOffer = () => {
      expect(screen.queryByRole('button', { name: 'Add one' })).toBeNull()
      expect(screen.queryByText(NO_MATCH)).toBeNull()
    }
    await search(user, 'Z')
    await screen.findByRole('button', { name: 'Add one' })

    await search(user, 'z')
    await findShown('Searching…')
    expectNoOffer()

    release()
    await screen.findByRole('alert')
    expectNoOffer()
  })

  test('GivenASearchThatFoundNobody_WhenItIsReadAgainAndFails_ThenOnlyTheFailureShows', async () => {
    const user = userEvent.setup()
    let isDown = false
    answerSearches(() =>
      isDown ? problem(500, 'UNEXPECTED_ERROR') : HttpResponse.json({ customers: [], more: false }),
    )
    const { queryClient } = renderComponent(<PickerForm saved={[]} />)
    await search(user, 'Zzz')
    await findShown(NO_MATCH)

    // As when the dispatcher comes back to the tab: what was read is read again.
    isDown = true
    await act(() => queryClient.refetchQueries())

    expect(await screen.findByRole('alert')).toBeDefined()
    expect(screen.queryByText(NO_MATCH)).toBeNull()
  })

  test('GivenTheLinkHasFocus_WhenTheSearchIsReadAgainAndFindsTheCustomer_ThenTheListOpensWithFocusInTheBox', async () => {
    const user = userEvent.setup()
    const { saved, readAgainWith } = await searchAndFocusAddLink(user)

    await readAgainWith(() => HttpResponse.json({ customers: [DANA], more: false }))

    await waitFor(() => expect(document.activeElement).toBe(picker()))
    expect(isListOpen()).toBe(true)
    expect(screen.getByText('Dana Levi')).toBeDefined()
    expect(screen.getByRole('status').textContent).toBe('Customers found: 1')
    await user.keyboard('{ArrowDown}{Enter}')
    await pressSave(user)
    await waitFor(() => expect(saved).toEqual([DANA.customerId]))
  })

  test('GivenTheListOpenedOnReturn_WhenEnterIsPressedWithNoHighlight_ThenNobodyIsChosen', async () => {
    const user = userEvent.setup()
    const { saved, readAgainWith } = await searchAndFocusAddLink(user)
    await readAgainWith(() => HttpResponse.json({ customers: [DANA], more: false }))
    await waitFor(() => expect(document.activeElement).toBe(picker()))

    expect(highlightedOption()).toBeUndefined()
    await user.keyboard('{Enter}')

    expect(picker()).toHaveProperty('value', 'Dana')
    expect(isListOpen()).toBe(true)
    await pressSave(user)
    expect(
      await screen.findByRole('combobox', {
        name: 'Customer',
        description: containing(NOT_CHOSEN),
      }),
    ).toBeDefined()
    expect(saved).toEqual([])
  })

  test('GivenTheLinkHasFocus_WhenTheSearchIsReadAgainAndFails_ThenTheBoxHasFocusAndClaimsNoList', async () => {
    const user = userEvent.setup()
    const { readAgainWith } = await searchAndFocusAddLink(user)

    await readAgainWith(() => problem(500, 'UNEXPECTED_ERROR'))

    expect(await screen.findByRole('alert')).toBeDefined()
    await waitFor(() => expect(document.activeElement).toBe(picker()))
    expect(isListOpen()).toBe(false)
  })

  test('GivenTheLinkHasFocus_WhenTheSearchIsReadAgainAndStillFindsNobody_ThenTheLinkKeepsIt', async () => {
    const user = userEvent.setup()
    const { link, readAgainWith } = await searchAndFocusAddLink(user)

    await readAgainWith(() => HttpResponse.json({ customers: [], more: false }))
    // One more turn of the page, in which a focus moved by the answer would have arrived.
    await user.keyboard('{Shift}')

    expect(document.activeElement).toBe(link)
    expect(isListOpen()).toBe(false)
  })

  test('GivenTheLinkHasFocus_WhenTheLanguageChanges_ThenTheLinkKeepsIt', async () => {
    const user = userEvent.setup()
    const { i18n, link } = await searchAndFocusAddLink(user)

    await act(() => i18n.changeLanguage('he'))
    // One more turn of the page, in which a focus moved by the change would have arrived.
    await user.keyboard('{Shift}')

    expect(document.activeElement).toBe(link)
  })

  test('GivenTryAgainHasFocus_WhenTheSearchIsReadAgainAndWorks_ThenTheListOpensWithFocusInTheBox', async () => {
    const user = userEvent.setup()
    const { readAgainWith } = await searchAndFocusTryAgain(user)

    await readAgainWith(() => HttpResponse.json({ customers: [DANA], more: false }))

    await waitFor(() => expect(document.activeElement).toBe(picker()))
    expect(screen.queryByRole('alert')).toBeNull()
    expect(isListOpen()).toBe(true)
    expect(screen.getByText('Dana Levi')).toBeDefined()
    expect(screen.getByRole('status').textContent).toBe('Customers found: 1')
    expect(highlightedOption()).toBeUndefined()
    expect(picker()).toHaveProperty('value', 'Dana')
  })

  test('GivenFocusElsewhereInTheForm_WhenAFailedSearchIsReadAgainAndWorks_ThenFocusStaysAndTheListIsClosed', async () => {
    const user = userEvent.setup()
    const { readAgainWith } = await searchAndFocusTryAgain(user)
    await user.tab()
    const saveButton = screen.getByRole('button', { name: 'Save' })
    expect(document.activeElement).toBe(saveButton)

    await readAgainWith(() => HttpResponse.json({ customers: [DANA], more: false }))
    await waitFor(() => expect(screen.queryByRole('alert')).toBeNull())
    // One more turn of the page, in which a focus moved by the answer would have arrived.
    await user.keyboard('{Shift}')

    expect(document.activeElement).toBe(saveButton)
    expect(isListOpen()).toBe(false)
  })

  // With no earlier answer, the message goes as the search starts again, and a new one comes.
  test('GivenTryAgainHasFocus_WhenTheSearchIsReadAgainAndFails_ThenTheBoxHasFocusAndClaimsNoList', async () => {
    const user = userEvent.setup()
    const { readAgainWith } = await searchAndFocusTryAgain(user)

    await readAgainWith(() => problem(503, 'TRY_AGAIN_LATER'))

    expect((await screen.findByRole('alert')).textContent).toContain('The server is busy')
    await waitFor(() => expect(document.activeElement).toBe(picker()))
    expect(isListOpen()).toBe(false)
  })

  test('GivenTryAgainHasFocus_WhenTheSearchIsReadAgainAndFindsNobody_ThenTheBoxHasFocusAndClaimsNoList', async () => {
    const user = userEvent.setup()
    const { readAgainWith } = await searchAndFocusTryAgain(user)

    await readAgainWith(() => HttpResponse.json({ customers: [], more: false }))

    await findShown(NO_MATCH)
    await waitFor(() => expect(document.activeElement).toBe(picker()))
    expect(isListOpen()).toBe(false)
  })

  // With an earlier answer, the message stays until the next one, so nothing goes with the focus in it.
  test('GivenAFailureAfterAnEarlierAnswer_WhenTryAgainIsPressed_ThenTheBoxHasFocusBeforeTheAnswer', async () => {
    const user = userEvent.setup()
    const { answerNextWith } = await searchAndFocusTryAgain(user, { foundNobodyFirst: true })
    const { release, released } = heldPromise()
    answerNextWith(async () => {
      await released
      return HttpResponse.json({ customers: [DANA], more: false })
    })

    await user.keyboard('{Enter}')

    await waitFor(() => expect(document.activeElement).toBe(picker()))
    expect(screen.getByRole('alert')).toBeDefined()
    release()
    expect(await screen.findByText('Dana Levi')).toBeDefined()
    expect(isListOpen()).toBe(true)
  })

  // With an earlier answer, one failure takes the other's place, and the button stays.
  test('GivenTryAgainHasFocus_WhenAnotherFailureTakesTheMessagesPlace_ThenTryAgainKeepsIt', async () => {
    const user = userEvent.setup()
    const { tryAgain, readAgainWith } = await searchAndFocusTryAgain(user, {
      foundNobodyFirst: true,
    })

    await readAgainWith(() => problem(503, 'TRY_AGAIN_LATER'))
    await screen.findByText('The server is busy and could not finish this just now.')
    await user.keyboard('{Shift}')

    expect(document.activeElement).toBe(tryAgain)
    expect(isListOpen()).toBe(false)
  })

  test('GivenTryAgainHasFocus_WhenARefusalWithNoTryAgainTakesTheMessagesPlace_ThenTheBoxHasFocus', async () => {
    const user = userEvent.setup()
    const { readAgainWith } = await searchAndFocusTryAgain(user, { foundNobodyFirst: true })

    await readAgainWith(() => problem(403, 'ACCESS_DENIED'))

    await waitFor(() => expect(screen.queryByRole('button', { name: 'Try again' })).toBeNull())
    await waitFor(() => expect(document.activeElement).toBe(picker()))
    expect(screen.getByRole('alert')).toBeDefined()
    expect(isListOpen()).toBe(false)
  })

  test('GivenOnlySpaces_WhenTyped_ThenNothingIsSearched', async () => {
    vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout'] })
    onTestFinished(() => void vi.useRealTimers())
    const searches = answerSearches({ customers: [DANA], more: false })
    renderComponent(<PickerForm saved={[]} />)

    // user-event would wait on the faked clock.
    fireEvent.change(picker(), { target: { value: '   ' } })
    await act(() => vi.advanceTimersByTimeAsync(LONGER_THAN_THE_PICKER_WAITS_MS))

    expect(searches).toEqual([])
    expect(isListOpen()).toBe(false)
  })

  test('GivenASaveOnItsWay_WhenTyping_ThenThePickerIsReadOnlyAndKeepsTheChoice', async () => {
    const user = userEvent.setup()
    answerSearches({ customers: [DANA], more: false })
    const saved: string[] = []
    const { release, released } = heldPromise()
    renderComponent(<PickerForm saved={saved} release={released} />)
    await search(user, 'Dan')
    await user.click(await screen.findByText('Dana Levi'))

    await user.click(screen.getByRole('button', { name: 'Save' }))
    await waitFor(() => expect(picker()).toHaveProperty('readOnly', true))
    await user.type(picker(), 'x')

    expect(picker()).toHaveProperty('value', 'Dana Levi')
    release()
    await waitFor(() => expect(saved).toEqual([DANA.customerId]))
    expect(picker()).toHaveProperty('readOnly', false)
  })

  test('GivenAListThatShrinksWhileTheArrowsArePressed_WhenEnterIsPressed_ThenOnlyAHighlightedCustomerIsChosen', async () => {
    const user = userEvent.setup()
    answerSearchesByText({ Da: [DAVID, DANA, DANIEL], Dan: [DANA, DANIEL] })
    const saved: string[] = []
    renderComponent(<PickerForm saved={saved} />)
    await search(user, 'Da')
    await screen.findByText('David Cohen')

    // Typed on, then the arrows, before the list for the new text has come.
    await user.keyboard('n{ArrowDown}')
    await waitFor(() => expect(screen.queryByText('David Cohen')).toBeNull())
    await screen.findByText('Dana Levi')
    await user.keyboard('{Enter}')
    expect(picker()).toHaveProperty('value', 'Dan')

    await user.keyboard('{ArrowDown}')
    expect(highlightedOption()).toContain('Dana Levi')
    await user.keyboard('{Enter}')
    await pressSave(user)

    await waitFor(() => expect(saved).toEqual([DANA.customerId]))
  })

  test('GivenAHighlightedCustomer_WhenTheSameSearchIsReadAgainAndListsFewer_ThenEnterChoosesNoOther', async () => {
    const user = userEvent.setup()
    let customers = [DANA, DANIEL, { ...DAVID, retired: false }]
    answerSearches(() => HttpResponse.json({ customers, more: false }))
    const { queryClient } = renderComponent(<PickerForm saved={[]} />)
    await search(user, 'Da')
    await screen.findByText('Dana Levi')
    await user.keyboard('{ArrowDown}{ArrowDown}')
    expect(highlightedOption()).toContain('Daniel Mor')

    customers = customers.slice(1)
    await act(() => queryClient.refetchQueries())
    await waitFor(() => expect(screen.queryByText('Dana Levi')).toBeNull())
    await user.keyboard('{Enter}')

    expect(picker()).toHaveProperty('value', 'Da')
  })

  test('GivenAnAnswerStillOnItsWay_WhenTheTextHasChanged_ThenTheOldAnswerIsNotShownUnderIt', async () => {
    const user = userEvent.setup()
    const { release, released } = heldPromise()
    server.use(
      http.post(SEARCH_PATH, async ({ request }) => {
        const text = await readSearchText(request)
        if (text === 'Dan') {
          await released
        }
        return HttpResponse.json({ customers: text === 'Dan' ? [DANA] : [], more: false })
      }),
    )
    renderComponent(<PickerForm saved={[]} />)
    await search(user, 'Da')
    await findShown(NO_MATCH)

    await user.keyboard('n')

    expect(screen.queryByText(NO_MATCH, { ignore: '[role="status"]' })).toBeNull()
    expect(await findShown('Searching…')).toBeDefined()
    release()
    expect(await screen.findByText('Dana Levi')).toBeDefined()
  })

  test('GivenAnEarlierSearchThatAnswersLast_WhenItAnswers_ThenItsCustomersAreNotListed', async () => {
    const user = userEvent.setup()
    const { release, released } = heldPromise()
    const asked: string[] = []
    server.use(
      http.post(SEARCH_PATH, async ({ request }) => {
        const text = await readSearchText(request)
        asked.push(text)
        if (text === 'Da') {
          await released
        }
        return HttpResponse.json({ customers: text === 'Da' ? [DAVID] : [DANA], more: false })
      }),
    )
    renderComponent(<PickerForm saved={[]} />)
    await search(user, 'Da')
    await waitFor(() => expect(asked).toEqual(['Da']))
    await search(user, 'n')
    await screen.findByText('Dana Levi')

    await act(async () => {
      release()
      await released
    })

    expect(screen.getByText('Dana Levi')).toBeDefined()
    expect(screen.queryByText('David Cohen')).toBeNull()
  })

  test('GivenACustomerChosen_WhenDownAndEnterArePressed_ThenTheChoiceStays', async () => {
    const user = userEvent.setup()
    answerSearches({ customers: [DANIEL, DANA], more: false })
    const saved: string[] = []
    renderComponent(<PickerForm saved={saved} />)
    await search(user, 'Dan')
    await user.click(await screen.findByText('Dana Levi'))

    await user.keyboard('{ArrowDown}')
    expect(highlightedOption()).toBeUndefined()
    await user.keyboard('{Enter}')

    // With a customer chosen, Enter in the box saves the form, as in a text field.
    await waitFor(() => expect(saved).toEqual([DANA.customerId]))
    expect(picker()).toHaveProperty('value', 'Dana Levi')
  })

  test('GivenAnEmptiedBox_WhenDownAndEnterArePressed_ThenNobodyIsChosen', async () => {
    const user = userEvent.setup()
    answerSearches({ customers: [DANA], more: false })
    const saved: string[] = []
    renderComponent(<PickerForm saved={saved} />)
    await search(user, 'Dan')
    await screen.findByText('Dana Levi')

    await user.clear(picker())
    expect(isListOpen()).toBe(false)
    await user.keyboard('{ArrowDown}{Enter}')

    expect(
      await screen.findByRole('combobox', {
        name: 'Customer',
        description: containing('This is required. Fill it in.'),
      }),
    ).toHaveProperty('value', '')
    expect(saved).toEqual([])
  })

  test('GivenASaveOnItsWay_WhenDownAndEnterArePressed_ThenTheChoiceStaysAndIsSavedOnce', async () => {
    const user = userEvent.setup()
    answerSearches({ customers: [DANIEL, DANA], more: false })
    const saved: string[] = []
    const { release, released } = heldPromise()
    renderComponent(<PickerForm saved={saved} release={released} />)
    await search(user, 'Dan')
    await user.click(await screen.findByText('Dana Levi'))
    await pressSave(user)
    await waitFor(() => expect(picker()).toHaveProperty('readOnly', true))

    await user.click(picker())
    await user.keyboard('{ArrowDown}{Enter}')
    expect(isListOpen()).toBe(false)
    release()

    await waitFor(() => expect(picker()).toHaveProperty('readOnly', false))
    expect(saved).toEqual([DANA.customerId])
    expect(picker()).toHaveProperty('value', 'Dana Levi')
  })

  test('GivenARetiredCustomerFirst_WhenDownIsPressed_ThenTheNextCustomerIsHighlightedAndChosen', async () => {
    const user = userEvent.setup()
    answerSearches({ customers: [DAVID, DANA], more: false })
    const saved: string[] = []
    renderComponent(<PickerForm saved={saved} />)
    await search(user, 'Da')
    await screen.findByText('Dana Levi')

    await user.keyboard('{ArrowDown}')
    expect(highlightedOption()).toContain('Dana Levi')
    await user.keyboard('{Enter}')
    await pressSave(user)

    await waitFor(() => expect(saved).toEqual([DANA.customerId]))
  })

  test('GivenResults_WhenACustomerIsChosenOrTheBoxIsLeft_ThenTheOpenListCloses', async () => {
    const user = userEvent.setup()
    answerSearches({ customers: [DANA], more: false })
    renderComponent(<PickerForm saved={[]} />)
    expect(isListOpen()).toBe(false)
    await search(user, 'Dan')
    const option = await screen.findByText('Dana Levi')
    expect(isListOpen()).toBe(true)

    await user.click(option)
    expect(isListOpen()).toBe(false)

    await user.type(picker(), '{Backspace}')
    await screen.findByText('Dana Levi')
    expect(isListOpen()).toBe(true)
    await user.tab()
    expect(isListOpen()).toBe(false)
  })

  test('GivenAListClosedWithEscape_WhenDownIsPressed_ThenItOpensOnItsFirstCustomer', async () => {
    const user = userEvent.setup()
    answerSearches({ customers: [DANA, DANIEL], more: false })
    renderComponent(<PickerForm saved={[]} />)
    await search(user, 'Dan')
    await screen.findByText('Dana Levi')
    await user.keyboard('{ArrowDown}{ArrowDown}{Escape}')
    expect(isListOpen()).toBe(false)

    await user.keyboard('{ArrowDown}')
    expect(isListOpen()).toBe(true)
    expect(highlightedOption()).toContain('Dana Levi')
    await user.keyboard('{Enter}')

    expect(picker()).toHaveProperty('value', 'Dana Levi')
  })

  test('GivenAHighlightInAListClosedWithEscape_WhenAClickOpensItAgain_ThenEnterChoosesNobody', async () => {
    const user = userEvent.setup()
    answerSearches({ customers: [DANA, DANIEL], more: false })
    renderComponent(<PickerForm saved={[]} />)
    await search(user, 'Dan')
    await screen.findByText('Dana Levi')
    await user.keyboard('{ArrowDown}{Escape}')

    await user.click(picker())
    expect(isListOpen()).toBe(true)
    // The box names nobody as highlighted any more, so Enter has nobody to choose.
    expect(highlightedOption()).toBeUndefined()
    await user.keyboard('{Enter}')

    expect(picker()).toHaveProperty('value', 'Dan')
  })

  test('GivenACustomerChosen_WhenAnotherIsSearchedForAndChosen_ThenItTakesItsPlace', async () => {
    const user = userEvent.setup()
    answerSearchesByText({ Dana: [DANA], Daniel: [DANIEL] })
    const saved: string[] = []
    renderComponent(<PickerForm saved={saved} />)
    await search(user, 'Dana')
    await user.click(await screen.findByText('Dana Levi'))

    await user.clear(picker())
    await search(user, 'Daniel')
    const second = await screen.findByText('Daniel Mor')
    expect(screen.queryByText('Dana Levi')).toBeNull()
    await user.click(second)
    await pressSave(user)

    await waitFor(() => expect(saved).toEqual([DANIEL.customerId]))
    expect(picker()).toHaveProperty('value', 'Daniel Mor')
  })

  test('GivenATextAndNoHighlight_WhenEnterIsPressed_ThenTheFormIsNeitherSentNorRefused', async () => {
    const user = userEvent.setup()
    answerSearches({ customers: [DANA], more: false })
    const saved: string[] = []
    renderComponent(<PickerForm saved={saved} />)

    await search(user, 'Dan{Enter}')
    await screen.findByText('Dana Levi')
    await user.keyboard('{Enter}')
    // One more key, so a form sent by the last one would have been refused by now.
    await user.keyboard('{ArrowDown}')

    expect(picker().getAttribute('aria-invalid')).not.toBe('true')
    expect(picker()).toHaveProperty('value', 'Dan')
    expect(saved).toEqual([])
  })

  test('GivenATextAndNoChoice_WhenSaved_ThenTheBoxAsksForAChoiceAndNotForText', async () => {
    const user = userEvent.setup()
    answerSearches({ customers: [DANA], more: false })
    const saved: string[] = []
    renderComponent(<PickerForm saved={saved} />)
    await search(user, 'Dan')
    await screen.findByText('Dana Levi')

    await pressSave(user)

    const box = await screen.findByRole('combobox', {
      name: 'Customer',
      description: containing(NOT_CHOSEN),
    })
    expect(document.activeElement).toBe(box)
    expect(screen.queryByText('This is required. Fill it in.')).toBeNull()
    expect(saved).toEqual([])
  })

  test('GivenASearch_WhenItsStateChanges_ThenOneStatusTellsAScreenReaderOfEach', async () => {
    const user = userEvent.setup()
    const { release, released } = heldPromise()
    server.use(
      http.post(SEARCH_PATH, async ({ request }) => {
        const text = await readSearchText(request)
        if (text === 'D') {
          await released
          return HttpResponse.json({ customers: [DANA, DANIEL], more: true })
        }
        return HttpResponse.json({ customers: text === 'Dan' ? [DANA] : [], more: false })
      }),
    )
    renderComponent(<PickerForm saved={[]} />)
    // There from the start: a region added with its text already in it is often not announced.
    const status = screen.getByRole('status')
    expect(status.textContent).toBe('')

    await search(user, 'D')
    expect(status.textContent).toBe('Searching…')
    release()
    await waitFor(() =>
      expect(status.textContent).toBe(
        'Only the first 2 matches are shown. Type more to narrow the list.',
      ),
    )
    await search(user, 'an')
    await waitFor(() => expect(status.textContent).toBe('Customers found: 1'))
    await search(user, 'x')
    await waitFor(() => expect(status.textContent).toBe(NO_MATCH))
    await user.tab()
    expect(status.textContent).toBe('')
    expect(screen.getByRole('status')).toBe(status)
    expect(screen.getByRole('listbox', { name: 'Customer', hidden: true })).toBeDefined()
  })

  test('GivenResults_WhenThePickerIsGone_ThenTheCacheForgetsTheCustomers', async () => {
    const user = userEvent.setup()
    answerSearches({ customers: [DANA], more: false })
    const { queryClient, unmount } = renderComponent(<PickerForm saved={[]} />)
    await search(user, 'Dan')
    await screen.findByText('Dana Levi')

    unmount()

    await waitFor(() => expect(queryClient.getQueryCache().getAll()).toEqual([]))
  })
})
