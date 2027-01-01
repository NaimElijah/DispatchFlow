import { expect, test } from 'vitest'
import { LINT_TIMEOUT, lintAs } from './lintAs.ts'

/** Lints one import line as if it sat in the given file, and says whether the import rule refused it. */
async function isRefused(filePath: string, specifier: string): Promise<boolean> {
  const messages = await lintAs(`import '${specifier}'\n`, filePath)
  return messages.some((message) => message.ruleId === 'no-restricted-imports')
}

test.each([
  ['src/routes/AppLayout.tsx', '../features/planning/routes.ts'],
  ['src/routes/AppLayout.tsx', '../features'],
  ['src/routes/AppLayout.tsx', '../routeTree.ts'],
  ['src/routes/AppLayout.tsx', '../test/renderApp.tsx'],
  ['src/features/fleet/depots/DepotsPage.tsx', '../../../router.ts'],
  ['src/features/fleet/depots/DepotsPage.tsx', '../../orders/routes.ts'],
  ['src/features/orders/import/ImportScreen.tsx', '../../planning/planQueries.ts'],
  ['src/components/PageHeader.tsx', '../routes/shellRoute.ts'],
  ['src/components/map/BaseMap.tsx', '../../features/planning/planQueries.ts'],
  ['src/lib/languageSetting.ts', '../components/TextLink.tsx'],
  ['src/lib/languageSetting.ts', '../i18n.ts'],
  ['src/components/form/fields/DateField.tsx', '../../../AppProviders.tsx'],
  ['src/features/planning/PlanPage.tsx', 'dayjs'],
  ['src/components/form/fields/DateField.tsx', 'dayjs/locale/he'],
  ['src/lib/versionedSave.ts', 'dayjs'],
  ['src/AppProviders.tsx', 'dayjs'],
  ['src/test/ExampleForm.tsx', 'dayjs'],
  ['src/features/planning/routes.ts', 'zod'],
  ['src/components/form/decideWhereProblemShows.ts', 'zod'],
  ['src/lib/problems.ts', 'zod/mini'],
  ['src/main.tsx', 'zod'],
  ['src/test/ExampleForm.tsx', 'zod'],
  ['src/DatesLanguage.tsx', 'zod'],
  ['src/App.tsx', './test/sendJson.ts'],
  ['src/main.tsx', './test/renderApp.tsx'],
  ['src/DatesLanguage.tsx', './test/sendJson.ts'],
  ['src/hooks/useThing.ts', '../test/sendJson.ts'],
  ['src/hooks/useThing.ts', 'dayjs'],
  ['src/hooks/useThing.ts', 'zod'],
  ['src/features/planning/selectionStore.ts', 'zustand/middleware'],
  ['src/lib/coreClient.ts', 'zustand/middleware/persist'],
  ['src/DatesLanguage.tsx', 'zustand/middleware'],
  ['src/hooks/useThing.ts', 'zustand/middleware'],
  ['src/hooks/useThing.ts', '../router.ts'],
  ['src/hooks/useThing.ts', '../App.tsx'],
])(
  'GivenAFileAt_%s_WhenItImports_%s_ThenLintRefusesTheImport',
  async (filePath, specifier) => {
    expect(await isRefused(filePath, specifier)).toBe(true)
  },
  LINT_TIMEOUT,
)

test.each([
  ['src/features/fleet/routes.ts', '../../routes/shellRoute.ts'],
  ['src/features/orders/import/ImportScreen.tsx', '../orders/NewOrderPage.tsx'],
  ['src/features/planning/PlanPage.tsx', '../../components/usePageTitle.ts'],
  ['src/routes/LanguageSwitch.tsx', '@dispatchflow/i18n'],
  ['src/routes/rootRoute.ts', '../lib/languageSetting.ts'],
  ['src/routes/NotFoundPage.tsx', '../components/TextLink.tsx'],
  ['src/routes/ErrorPage.test.tsx', '../test/renderApp.tsx'],
  ['src/routeTree.ts', './features/planning/routes.ts'],
  ['src/DatesLanguage.tsx', 'dayjs/locale/he'],
  ['src/components/form/fields/DateField.test.tsx', 'dayjs'],
  ['src/components/form/decideWhereProblemShows.ts', '@dispatchflow/schemas'],
  ['src/components/form/SchemaForm.test.tsx', 'zod'],
  ['src/hooks/useThing.test.ts', '../test/renderApp.tsx'],
  ['src/hooks/useThing.ts', '../lib/coreClient.ts'],
  ['src/features/planning/selectionStore.ts', 'zustand'],
])(
  'GivenAFileAt_%s_WhenItImports_%s_ThenLintAllowsTheImport',
  async (filePath, specifier) => {
    expect(await isRefused(filePath, specifier)).toBe(false)
  },
  LINT_TIMEOUT,
)

/** Lints code as if it sat in the given file, and says whether the import rule refused it. */
async function isCodeRefused(filePath: string, code: string): Promise<boolean> {
  const messages = await lintAs(code, filePath)
  return messages.some((message) => message.ruleId === 'no-restricted-imports')
}

// Only BaseMap sets up MapLibre's tiles protocol and worker and shows the credits (NFR-18,
// NFR-289), so a map drawn anywhere else would draw no tiles and no credits.
test.each([
  ['src/features/planning/PlanPage.tsx', "import { Map } from 'react-map-gl/maplibre'\n"],
  ['src/features/planning/PlanPage.tsx', "import Map from 'react-map-gl/maplibre'\n"],
  ['src/features/planning/PlanPage.tsx', "import * as maps from 'react-map-gl/maplibre'\n"],
  ['src/components/RouteMap.tsx', "import { Map as RouteMap } from 'react-map-gl/maplibre'\n"],
  ['src/routes/AppLayout.tsx', "import { Map } from '@vis.gl/react-maplibre'\n"],
  ['src/lib/mapThing.ts', "import maplibre from 'maplibre-gl'\n"],
  ['src/features/planning/PlanPage.tsx', "import 'maplibre-gl/dist/maplibre-gl.css'\n"],
  ['src/App.tsx', "import { addProtocol } from 'maplibre-gl'\n"],
  ['src/test/mapThing.tsx', "import { Map } from 'react-map-gl/maplibre'\n"],
])(
  'GivenAFileAt_%s_WhenItDrawsAMapWithout_BaseMap_%s_ThenLintRefusesIt',
  async (filePath, code) => {
    expect(await isCodeRefused(filePath, code)).toBe(true)
  },
  LINT_TIMEOUT,
)

test.each([
  [
    'src/features/planning/PlanPage.tsx',
    "import { Layer, Source, useMap } from 'react-map-gl/maplibre'\n",
  ],
  ['src/features/planning/PlanPage.tsx', "import type { LngLat } from 'maplibre-gl'\n"],
  ['src/components/map/BaseMap.tsx', "import { Map } from 'react-map-gl/maplibre'\n"],
  ['src/components/map/loadMapLibre.ts', "import maplibre from 'maplibre-gl'\n"],
  ['src/components/map/BaseMap.test.tsx', "import * as maplibre from 'maplibre-gl'\n"],
])(
  'GivenAFileAt_%s_WhenItImports_%s_ThenLintAllowsTheMapImport',
  async (filePath, code) => {
    expect(await isCodeRefused(filePath, code)).toBe(false)
  },
  LINT_TIMEOUT,
)

// Zod's setting that keeps it from compiling code is set where @dispatchflow/schemas takes Zod, so
// the app takes `z` from that package; its types alone may still come from Zod (ADR-154).
test(
  'GivenAFileOfTheApp_WhenItImportsOnlyZodsTypes_ThenLintAllowsTheImport',
  async () => {
    const messages = await lintAs(
      "import type { z } from 'zod'\nexport type Schema = z.ZodType\n",
      'src/components/form/useSchemaForm.ts',
    )
    expect(messages.filter((message) => message.ruleId === 'no-restricted-imports')).toEqual([])
  },
  LINT_TIMEOUT,
)
