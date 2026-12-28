import { act, fireEvent, screen } from '@testing-library/react'
import { afterEach, describe, expect, test, vi } from 'vitest'
import { useNotifySaved } from './components/useNotifySaved.ts'
import classes from './SavedNotices.module.css'
import stylesheet from './SavedNotices.module.css?inline'
import { renderComponent } from './test/renderComponent.tsx'

/** The browser's own text size, which a media query's `em` is counted in. */
const PX_PER_EM = 16

/** A button that saves a record named by its own label, as a form does. */
function SaveProbe({ record }: { readonly record: string }) {
  const notifySaved = useNotifySaved()
  return (
    <button type="button" onClick={() => notifySaved({ text: `${record} saved` })}>
      {record}
    </button>
  )
}

function saveRecord(record: string) {
  fireEvent.click(screen.getByRole('button', { name: record }))
}

/** The box that holds a record's notice, with every other notice at the same place. */
function containerOfNotice(record: string): Element | null {
  return screen.getByText(`${record} saved`).closest('[data-position]')
}

/**
 * Where on the window a record's notice is. jsdom lays nothing out, so this reads the attribute
 * that Mantine's stylesheet places a notice by; the boxes themselves were measured in a browser.
 */
function placeOfNotice(record: string): string | null | undefined {
  return containerOfNotice(record)?.getAttribute('data-position')
}

/**
 * The queries about the width that `openWindowOfWidth` could not answer. They are kept for
 * `afterEach` to fail on, because Mantine's `useMediaQuery` swallows an error thrown to it.
 */
const unansweredWidthQueries: string[] = []

/** Answers media queries about the width as a window this wide would, and no to every other. */
function openWindowOfWidth(widthPx: number) {
  const answerNothing = window.matchMedia
  vi.spyOn(window, 'matchMedia').mockImplementation((query) => {
    const limitEm = /^\(width < ([\d.]+)em\)$/.exec(query)?.[1]
    if (limitEm === undefined && query.includes('width')) {
      unansweredWidthQueries.push(query)
    }
    return {
      ...answerNothing(query),
      matches: limitEm !== undefined && widthPx < Number(limitEm) * PX_PER_EM,
    }
  })
}

describe('SavedNotices', () => {
  afterEach(() => {
    vi.restoreAllMocks()
    const unanswered = unansweredWidthQueries.splice(0)
    // Soft: a throw here would keep setup.ts from unmounting the page before the next test.
    expect.soft(unanswered, "width queries openWindowOfWidth can't answer").toEqual([])
  })

  test('GivenHebrew_WhenARecordIsSaved_ThenTheNoticeIsAtTheEndSide', () => {
    renderComponent(<SaveProbe record="Depot" />, { language: 'he' })

    saveRecord('Depot')

    expect(placeOfNotice('Depot')).toBe('bottom-left')
  })

  test('GivenEnglish_WhenARecordIsSaved_ThenTheNoticeIsAtTheEndSide', () => {
    renderComponent(<SaveProbe record="Depot" />, { language: 'en' })

    saveRecord('Depot')

    expect(placeOfNotice('Depot')).toBe('bottom-right')
  })

  test('GivenANoticeShown_WhenTheLanguageIsSwitched_ThenTheNextNoticeIsAtTheOtherSide', async () => {
    const { i18n } = renderComponent(
      <>
        <SaveProbe record="Depot" />
        <SaveProbe record="Vehicle" />
      </>,
      { language: 'en' },
    )
    saveRecord('Depot')
    expect(placeOfNotice('Depot')).toBe('bottom-right')

    await act(() => i18n.changeLanguage('he'))
    saveRecord('Vehicle')

    expect(placeOfNotice('Vehicle')).toBe('bottom-left')
  })

  // 767 px is the widest window whose menu folds behind its button (AppLayout.module.css).
  test.each([
    { widthPx: 320, language: 'he' },
    { widthPx: 320, language: 'en' },
    { widthPx: 767, language: 'he' },
    { widthPx: 767, language: 'en' },
  ] as const)(
    'GivenANarrowWindow_WhenARecordIsSaved_ThenTheNoticeIsAwayFromSave ($widthPx px, $language)',
    ({ widthPx, language }) => {
      openWindowOfWidth(widthPx)
      renderComponent(<SaveProbe record="Depot" />, { language })

      saveRecord('Depot')

      expect(placeOfNotice('Depot')).toBe('top-center')
    },
  )

  test('GivenANarrowWindow_WhenARecordIsSaved_ThenThePageKeepsRoomForTheNotice', () => {
    openWindowOfWidth(320)
    renderComponent(<SaveProbe record="Depot" />)

    saveRecord('Depot')

    expect([...(containerOfNotice('Depot')?.classList ?? [])]).toContain(classes.atTop)
    // jsdom scrolls nothing, so the stylesheet itself says that the class makes the room. The class
    // carries another hash in a stylesheet read as text.
    const rules = stylesheet.replaceAll(/\/\*.*?\*\//gs, '')
    expect(rules).toMatch(
      /:root:has\(\.\w*atTop\w* \[role=['"]alert['"]\]\)\s*\{[^}]*scroll-padding-block-start:/,
    )
  })

  test('GivenTheNarrowestWideWindow_WhenARecordIsSaved_ThenTheNoticeIsAtTheEndSide', () => {
    openWindowOfWidth(768)
    renderComponent(<SaveProbe record="Depot" />, { language: 'he' })

    saveRecord('Depot')

    expect(placeOfNotice('Depot')).toBe('bottom-left')
  })
})
