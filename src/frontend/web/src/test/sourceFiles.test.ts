import { expect, test } from 'vitest'

// The app's source is `.ts` and `.tsx` alone. ESLint's configuration names those two, so a
// `.mts` or `.cts` file matches no configuration and is never linted, and a `.js` or `.jsx` file
// gets none of the rules that keep the server calls in one client, though `tsc` and Vite build
// them all (ADR-162). The glob names the files without loading any of them.
const OUTSIDE_THE_LINT = import.meta.glob('/src/**/*.{js,jsx,mjs,cjs,mts,cts}')

test('GivenTheAppsSource_WhenItsFilesAreListed_ThenEachIsTypeScriptThatTheLintReads', () => {
  expect(Object.keys(OUTSIDE_THE_LINT)).toEqual([])
})
