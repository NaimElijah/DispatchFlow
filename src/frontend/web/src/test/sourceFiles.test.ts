import { expect, test } from 'vitest'

// The app's source is `.ts` and `.tsx` alone. ESLint's configuration names those two, so a
// `.mts` or `.cts` file matches no configuration and is never linted, and a `.js` or `.jsx` file
// gets none of the rules that keep the server calls in one client, though `tsc` and Vite build
// them all (ADR-162). The globs name the files without loading any of them; `exhaustive` makes
// Vite look in dot-folders and at dotfiles too, which it skips otherwise.
const OUTSIDE_THE_LINT = import.meta.glob('/src/**/*.{js,jsx,mjs,cjs,mts,cts}', {
  exhaustive: true,
})

/**
 * The app's entry, by the same root: should the root stop matching, the check above would find
 * nothing and pass. Not this file, which Vite leaves out of its own globs.
 */
const ENTRY = import.meta.glob('/src/main.tsx', { exhaustive: true })

test('GivenTheAppsSource_WhenItsFilesAreListed_ThenEachIsTypeScriptThatTheLintReads', () => {
  expect(Object.keys(ENTRY)).toEqual(['/src/main.tsx'])
  expect(Object.keys(OUTSIDE_THE_LINT)).toEqual([])
})
