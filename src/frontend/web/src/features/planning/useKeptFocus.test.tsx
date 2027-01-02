import { fireEvent, render, screen, waitFor } from '@testing-library/react'
import { useState } from 'react'
import { createPortal } from 'react-dom'
import { expect, test } from 'vitest'
import { useKeptFocus } from './useKeptFocus.ts'

/**
 * A part with a button that can go and a dialog of its own outside its element, beside a button
 * that stays.
 */
function Part() {
  const keptFocus = useKeptFocus<HTMLDivElement>()
  const [steps, setSteps] = useState(0)

  return (
    <>
      <div role="group" aria-label="Part" tabIndex={-1} {...keptFocus}>
        {steps === 0 && <button>Goes</button>}
        {steps > 0 && <p>Step {steps}</p>}
        {createPortal(<input aria-label="In the part's dialog" />, document.body)}
      </div>
      <button onClick={() => setSteps(steps + 1)}>Next step</button>
    </>
  )
}

/** Changes the part as an answer from the core would: without touching the focus. */
async function goToNextStep() {
  fireEvent.click(screen.getByRole('button', { name: 'Next step' }))
  await screen.findByText('Step 1')
}

test('GivenFocusOnAButtonThatGoes_WhenThePartChanges_ThenThePartTakesTheFocus', async () => {
  render(<Part />)
  screen.getByRole('button', { name: 'Goes' }).focus()

  await goToNextStep()

  await waitFor(() => expect(document.activeElement).toBe(screen.getByRole('group')))
})

test('GivenFocusMovedOutOfThePart_WhenThePartChanges_ThenItStaysWhereTheUserPutIt', async () => {
  render(<Part />)
  screen.getByRole('button', { name: 'Goes' }).focus()
  const outside = screen.getByRole('button', { name: 'Next step' })
  outside.focus()

  await goToNextStep()

  expect(document.activeElement).toBe(outside)
})

// React tells the part of a focus inside its dialog, though the dialog's element is elsewhere.
test('GivenFocusInADialogThePartOpened_WhenThePartChanges_ThenTheDialogKeepsIt', async () => {
  render(<Part />)
  const inDialog = screen.getByRole('textbox', { name: "In the part's dialog" })
  inDialog.focus()

  await goToNextStep()

  expect(document.activeElement).toBe(inDialog)
})
