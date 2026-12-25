import { choice, z } from '@dispatchflow/schemas'
import { screen, waitFor } from '@testing-library/react'
import { userEvent } from '@testing-library/user-event'
import { http, HttpResponse } from 'msw/http'
import { useState } from 'react'
import { describe, expect, test } from 'vitest'
import { SaveButton } from '../../../components/form/SaveButton.tsx'
import { SchemaForm } from '../../../components/form/SchemaForm.tsx'
import { useSchemaForm } from '../../../components/form/useSchemaForm.ts'
import { renderComponent } from '../../../test/renderComponent.tsx'
import { server } from '../../../test/server.ts'
import { CustomerPicker } from './CustomerPicker.tsx'
import type { CustomerSearchResult, CustomerSummary } from './searchCustomers.ts'

const CUSTOMERS_PATH = '/api/v1/customers'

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

const pickerSchema = z.object({ customerId: choice })

type User = ReturnType<typeof userEvent.setup>

/** Answers each search with this result, and records the search texts and limits asked for. */
function answeringSearches(
  result: CustomerSearchResult | (() => Response),
): { text: string | null; limit: string | null }[] {
  const searches: { text: string | null; limit: string | null }[] = []
  server.use(
    http.get(CUSTOMERS_PATH, ({ request }) => {
      const query = new URL(request.url).searchParams
      searches.push({ text: query.get('text'), limit: query.get('limit') })
      return typeof result === 'function' ? result() : HttpResponse.json(result)
    }),
  )
  return searches
}

/**
 * A form of the picker alone, whose save waits for `release` when one is given, and records what
 * it saved.
 */
function PickerForm({
  saved,
  release,
}: {
  readonly saved: string[]
  readonly release?: Promise<void>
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
        required
      />
      <SaveButton>Save</SaveButton>
    </SchemaForm>
  )
}

/** Matches an accessible description that holds this text: a refusal and its hint make one. */
const containing = (text: string) => (description: string) => description.includes(text)

const picker = () => screen.getByRole('textbox', { name: 'Customer' })

async function search(user: User, text: string) {
  await user.type(picker(), text)
}

describe('the customer picker', () => {
  test('GivenTypedText_WhenTheCustomerPickerSearches_ThenTheMatchingCustomersAreListed', async () => {
    const user = userEvent.setup()
    const searches = answeringSearches({ customers: [DANA], more: false })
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
    expect(searches).toEqual([{ text: 'Dana', limit: '20' }])
  })

  test('GivenMoreMatchesThanTheLimit_WhenListed_ThenThePickerSaysTheListWasCut', async () => {
    const user = userEvent.setup()
    answeringSearches({ customers: [DANA, DAVID], more: true })
    renderComponent(<PickerForm saved={[]} />)

    await search(user, 'D')

    expect(
      await screen.findByText('Only the first 2 matches are shown. Type more to narrow the list.'),
    ).toBeDefined()
  })

  test('GivenNoMoreMatchesThanListed_WhenListed_ThenThePickerSaysNothingWasCut', async () => {
    const user = userEvent.setup()
    answeringSearches({ customers: [DANA], more: false })
    renderComponent(<PickerForm saved={[]} />)

    await search(user, 'Dana')

    await screen.findByText('Dana Levi')
    expect(screen.queryByText(/Type more to narrow the list/)).toBeNull()
  })

  test('GivenACustomerChosen_WhenSaved_ThenTheFormHoldsItsIdAndTheBoxItsName', async () => {
    const user = userEvent.setup()
    answeringSearches({ customers: [DANA], more: false })
    const saved: string[] = []
    renderComponent(<PickerForm saved={saved} />)
    await search(user, 'Dan')

    await user.click(await screen.findByText('Dana Levi'))
    await user.click(screen.getByRole('button', { name: 'Save' }))

    await waitFor(() => expect(saved).toEqual([DANA.customerId]))
    expect(picker()).toHaveProperty('value', 'Dana Levi')
    // The chosen customer's phone and address describe the box, in place of the hint.
    expect(
      screen.getByRole('textbox', {
        name: 'Customer',
        description: '050-001-2345 · Herzl 5, Be’er Sheva',
      }),
    ).toBeDefined()
  })

  test('GivenACustomerChosen_WhenTheTextIsChangedAndSaved_ThenTheChoiceIsGoneAndTheFormRefusesIt', async () => {
    const user = userEvent.setup()
    answeringSearches({ customers: [DANA], more: false })
    const saved: string[] = []
    renderComponent(<PickerForm saved={saved} />)
    await search(user, 'Dan')
    await user.click(await screen.findByText('Dana Levi'))

    await user.type(picker(), '{Backspace}')
    await user.click(screen.getByRole('button', { name: 'Save' }))

    expect(
      await screen.findByRole('textbox', {
        name: 'Customer',
        description: containing('This is required. Fill it in.'),
      }),
    ).toBeDefined()
    expect(document.activeElement).toBe(picker())
    expect(saved).toEqual([])
  })

  test('GivenARetiredCustomer_WhenListed_ThenItShowsAsRetiredAndCannotBeChosen', async () => {
    const user = userEvent.setup()
    answeringSearches({ customers: [DANA, DAVID], more: false })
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
      await screen.findByRole('textbox', {
        name: 'Customer',
        description: containing('This is required. Fill it in.'),
      }),
    ).toBeDefined()
    expect(saved).toEqual([])
  })

  test('GivenNoCustomerMatches_WhenSearched_ThenThePickerSaysSo', async () => {
    const user = userEvent.setup()
    answeringSearches({ customers: [], more: false })
    renderComponent(<PickerForm saved={[]} />)

    await search(user, 'Zzz')

    expect(
      await screen.findByText(
        'No customer matches. Check the spelling, or add the customer first.',
      ),
    ).toBeDefined()
  })

  test('GivenTheSearchFails_WhenSearched_ThenThePickerSaysSo', async () => {
    const user = userEvent.setup()
    answeringSearches(() =>
      HttpResponse.json(
        {
          type: 'about:blank',
          title: 'TRY_AGAIN_LATER',
          status: 503,
          code: 'TRY_AGAIN_LATER',
          params: {},
          traceId: '4bf92f3577b34da6a3ce929d0e0e4736',
        },
        { status: 503, headers: { 'Content-Type': 'application/problem+json' } },
      ),
    )
    renderComponent(<PickerForm saved={[]} />)

    await search(user, 'Dana')

    expect(
      await screen.findByText('The search failed. Change the text to try again.'),
    ).toBeDefined()
  })

  test('GivenATabPastedIntoTheText_WhenSearched_ThenItIsSentAsASpace', async () => {
    const user = userEvent.setup()
    const searches = answeringSearches({ customers: [], more: false })
    renderComponent(<PickerForm saved={[]} />)

    await user.click(picker())
    await user.paste('Dana\tLevi')

    await waitFor(() => expect(searches).toEqual([{ text: 'Dana Levi', limit: '20' }]))
  })

  test('GivenOnlySpaces_WhenTyped_ThenNothingIsSearched', async () => {
    const user = userEvent.setup()
    const searches = answeringSearches({ customers: [DANA], more: false })
    renderComponent(<PickerForm saved={[]} />)

    await search(user, '   ')

    // Longer than the picker waits before it searches.
    await new Promise((resolve) => setTimeout(resolve, 400))
    expect(searches).toEqual([])
  })

  test('GivenASaveOnItsWay_WhenTyping_ThenThePickerIsReadOnlyAndKeepsTheChoice', async () => {
    const user = userEvent.setup()
    answeringSearches({ customers: [DANA], more: false })
    const saved: string[] = []
    let open = () => undefined as void
    const release = new Promise<void>((resolve) => {
      open = resolve
    })
    renderComponent(<PickerForm saved={saved} release={release} />)
    await search(user, 'Dan')
    await user.click(await screen.findByText('Dana Levi'))

    await user.click(screen.getByRole('button', { name: 'Save' }))
    await waitFor(() => expect(picker()).toHaveProperty('readOnly', true))
    await user.type(picker(), 'x')

    expect(picker()).toHaveProperty('value', 'Dana Levi')
    open()
    await waitFor(() => expect(saved).toEqual([DANA.customerId]))
    expect(picker()).toHaveProperty('readOnly', false)
  })
})
