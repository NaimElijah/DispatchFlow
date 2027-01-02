import { readdirSync } from 'node:fs'
import { htmlSinks, reactVite, typeChecked } from '@dispatchflow/eslint-config'
import { defineConfig, globalIgnores } from 'eslint/config'

/** The modules directly under `src/` that assemble the app: no app code below them imports them. */
const APP_MODULES = [
  'main',
  'App',
  'AppErrorBoundary',
  'AppProviders',
  'DatesLanguage',
  'DocumentLanguage',
  'i18n',
  'router',
  'routeTree',
]

/** The feature folders, one per bounded context (ADR-130), read from `src/features/`. */
const FEATURES = readdirSync(new URL('./src/features/', import.meta.url), { withFileTypes: true })
  .filter((entry) => entry.isDirectory())
  .map((entry) => entry.name)

/** Tests may import anything: they assemble the app through `src/test/`. */
const TEST_FILES = ['**/*.test.{ts,tsx}']

const toAppModules = {
  regex: `^(\\.\\./)+(${APP_MODULES.join('|')})(\\.tsx?)?$`,
  message:
    'Only src/ itself, the router and the tests assemble the app: import what you need from below, not from src/ (ADR-143, ADR-144).',
}

/** The one file that loads Day.js's Hebrew names, for Mantine's date pickers (ADR-153). */
const DAYJS_LOCALE_FILE = 'src/DatesLanguage.tsx'

const toDayjs = {
  regex: '^dayjs(/|$)',
  message:
    "Day.js is only @mantine/dates' own helper: show a date through @dispatchflow/formatters and Intl, and do its arithmetic with date-fns (TS §10, ADR-153).",
}

/**
 * Refuses a value import of Zod itself: @dispatchflow/schemas turns off Zod's run-time compiling
 * (ADR-069's policy) where it takes Zod, before any schema is built (ADR-154). Types may still come
 * from Zod.
 */
const toZod = {
  regex: '^zod(/|$)',
  allowTypeImports: true,
  message:
    "Take z from @dispatchflow/schemas, which turns off Zod's run-time compiling before any schema is built (ADR-154).",
}

/**
 * Zustand's own middleware, of which `persist` writes a store to the browser's storage, where it
 * would outlive the session (NFR-230, NFR-269). A store needs none of the rest.
 */
const toStoreMiddleware = {
  regex: '^zustand/middleware(/|$)',
  message:
    "Keep a store in memory only: Zustand's middleware holds persist, which writes it to the browser's storage (NFR-230).",
}

/**
 * `fetchFromCore`, the fetch the one client sends through: a call made with it alone names no app
 * and is checked against no type (ADR-082, ADR-161).
 */
const toFetchFromCore = {
  regex: '(^|/)coreCalls(\\.[cm]?[jt]s)?$',
  importNames: ['fetchFromCore'],
  message:
    "Call the core through lib/coreClient.ts's coreClient: fetchFromCore alone names no app and checks no type (ADR-161).",
}

/** The one client of the core, the one file that sends through `fetchFromCore`. */
const CORE_CLIENT_FILE = 'src/lib/coreClient.ts'

const SERVER_MESSAGE =
  "Call the core through lib/coreClient.ts's coreClient, which @dispatchflow/api-client builds (ADR-161)."

/**
 * The browser's globals that send a request, or load a script that can send one.
 * `navigator.sendBeacon` sends too, but is no global, so the property rule below adds it. The lint
 * can't see some ways round it, such as `Reflect.get(window, 'fetch')`, a computed property or
 * `import()`: there only the Content Security Policy's `connect-src` limits where a request goes
 * (ADR-162).
 */
const SENDERS = [
  'fetch',
  'fetchLater',
  'XMLHttpRequest',
  'EventSource',
  'WebSocket',
  'WebTransport',
  'RTCPeerConnection',
  'Worker',
  'SharedWorker',
]

/**
 * Refuses a call of the one client whose path isn't written out as a string literal: one built from
 * input, or cast from another string, can reach another operation under `/api/v1`, such as
 * `/plans/../orders/1/cancel`, which the client's URL check can't tell from its own (ADR-162).
 */
const literalCorePath = {
  selector: "CallExpression[callee.object.name='coreClient'][arguments.0.type!='Literal']",
  message:
    "Write a coreClient call's path as the contract's own string literal: a path built from input can reach another operation (ADR-162).",
}

const MAP_MESSAGE =
  "Draw a map through components/map/BaseMap: it alone sets up MapLibre's tiles protocol and worker and shows the credits OpenStreetMap and Esri ask for (NFR-18, NFR-289). Source, Layer and useMap stay free."

/** MapLibre itself, which only `components/map/` loads and sets up; its types stay free. */
const toMapLibre = {
  regex: '^maplibre-gl(/|$)',
  allowTypeImports: true,
  message: MAP_MESSAGE,
}

/** react-map-gl's `Map`, which draws no tiles and no credits unless `BaseMap` sets them up. */
const toMapComponent = {
  regex: '^(react-map-gl|@vis\\.gl/react-maplibre)(/|$)',
  importNames: ['Map', 'default'],
  message: MAP_MESSAGE,
}

/** Both, refused everywhere but `components/map/` and the tests. */
const toMaps = [toMapLibre, toMapComponent]

/** The folder of the one map the app draws on, `BaseMap`, which may load MapLibre. */
const MAP_FOLDER = 'src/components/map/**'

const toTestCode = {
  regex: '(^|/)test(/|$)',
  message: 'Test code stays out of the app: only a test file imports src/test/ (ADR-144).',
}

/**
 * The pattern that refuses an import into any of the named folders, a bare `../features` included.
 *
 * @param {string[]} folders the folders the files may not import from
 */
function toFolders(folders) {
  return {
    regex: `(^|/)(${folders.join('|')})(/|$)`,
    message: `Imports point from src/ to features/, routes/, components/ and lib/, never back, and no feature imports another: this file may not import from ${folders.join(', ')} (ADR-143, ADR-144).`,
  }
}

/**
 * Refuses the given import patterns in the given non-test files. ESLint checks static imports and
 * re-exports, type-only ones included unless a pattern allows them, and not `import()` expressions.
 *
 * @param {string[]} files the files the patterns apply to
 * @param {object[]} patterns `no-restricted-imports` patterns; a later block replaces, not merges
 * @param {string[]} [ignores] files among them the patterns spare, beside the tests
 */
function forbidImports(files, patterns, ignores = []) {
  return {
    files,
    ignores: [...TEST_FILES, ...ignores],
    rules: { 'no-restricted-imports': ['error', { patterns }] },
  }
}

export default defineConfig([
  globalIgnores(['dist']),
  reactVite,
  typeChecked(import.meta.dirname),
  // Only @dispatchflow/api-client calls the core (TS §10, ADR-161): the app's one client sends
  // through coreCalls.ts's fetchFromCore, and the tests call fetch to try MSW itself.
  {
    files: ['src/**/*.{ts,tsx}'],
    ignores: ['src/lib/coreCalls.ts', 'src/test/**', '**/*.test.{ts,tsx}'],
    rules: {
      'no-restricted-globals': [
        'error',
        ...SENDERS.map((name) => ({ name, message: SERVER_MESSAGE })),
      ],
      // On any object, so window.fetch, globalThis.navigator.sendBeacon and a destructured fetch
      // are refused too.
      'no-restricted-properties': [
        'error',
        ...[...SENDERS, 'sendBeacon'].map((property) => ({ property, message: SERVER_MESSAGE })),
      ],
    },
  },
  // Every other file of the app, such as one in a folder that doesn't exist yet. Each
  // `forbidImports` block below replaces it for the files it names.
  forbidImports(
    ['src/**/*.{ts,tsx}'],
    [toAppModules, toTestCode, toDayjs, toZod, toStoreMiddleware, toFetchFromCore, ...toMaps],
    ['src/test/**', CORE_CLIENT_FILE],
  ),
  // reactVite's HTML sinks stay: no-restricted-syntax takes one list, and this one replaces it.
  {
    files: ['src/**/*.{ts,tsx}'],
    rules: { 'no-restricted-syntax': ['error', ...htmlSinks, literalCorePath] },
  },
  ...FEATURES.map((feature) =>
    forbidImports(
      [`src/features/${feature}/**`],
      [
        toAppModules,
        toTestCode,
        toDayjs,
        toZod,
        toStoreMiddleware,
        toFetchFromCore,
        ...toMaps,
        toFolders(FEATURES.filter((other) => other !== feature)),
      ],
    ),
  ),
  forbidImports(
    ['src/routes/**'],
    [
      toAppModules,
      toTestCode,
      toDayjs,
      toZod,
      toStoreMiddleware,
      toFetchFromCore,
      ...toMaps,
      toFolders(['features']),
    ],
  ),
  forbidImports(
    ['src/components/**'],
    [
      toAppModules,
      toTestCode,
      toDayjs,
      toZod,
      toStoreMiddleware,
      toFetchFromCore,
      ...toMaps,
      toFolders(['features', 'routes']),
    ],
    [MAP_FOLDER],
  ),
  // The one map, which loads MapLibre and draws react-map-gl's Map.
  forbidImports(
    [MAP_FOLDER],
    [
      toAppModules,
      toTestCode,
      toDayjs,
      toZod,
      toStoreMiddleware,
      toFetchFromCore,
      toFolders(['features', 'routes']),
    ],
  ),
  forbidImports(
    ['src/lib/**'],
    [
      toAppModules,
      toTestCode,
      toDayjs,
      toZod,
      toStoreMiddleware,
      toFetchFromCore,
      ...toMaps,
      toFolders(['features', 'routes', 'components']),
    ],
    [CORE_CLIENT_FILE],
  ),
  // The one client sends through fetchFromCore.
  forbidImports(
    [CORE_CLIENT_FILE],
    [
      toAppModules,
      toTestCode,
      toDayjs,
      toZod,
      toStoreMiddleware,
      ...toMaps,
      toFolders(['features', 'routes', 'components']),
    ],
  ),
  forbidImports(
    ['src/*.{ts,tsx}'],
    [toTestCode, toDayjs, toZod, toStoreMiddleware, toFetchFromCore, ...toMaps],
    [DAYJS_LOCALE_FILE],
  ),
  // The one file that may load Day.js still takes Zod only from @dispatchflow/schemas.
  forbidImports(
    [DAYJS_LOCALE_FILE],
    [toTestCode, toZod, toStoreMiddleware, toFetchFromCore, ...toMaps],
  ),
  // The tests' own helpers, which no other `forbidImports` block covers; test files stay free.
  forbidImports(['src/test/**'], [toDayjs, toZod, toStoreMiddleware, ...toMaps]),
])
