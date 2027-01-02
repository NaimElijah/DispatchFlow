import { readFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import react from '@vitejs/plugin-react'
import { searchForWorkspaceRoot } from 'vite'
import { defineConfig } from 'vitest/config'

/**
 * ADR-069's Content Security Policy, as ADR-232 amends it, which `vite preview` sends so that a
 * production build can be checked against it before Caddy serves it. `connect-src` names only our own
 * origin until GlitchTip's address is chosen (ADR-079). The dev server sends no policy: Vite injects
 * its own scripts and styles there.
 */
const CONTENT_SECURITY_POLICY = [
  "default-src 'self'",
  "img-src 'self' blob: data:",
  "connect-src 'self'",
  "worker-src 'self'",
  "frame-ancestors 'none'",
  "base-uri 'none'",
  "form-action 'self'",
  "object-src 'none'",
].join('; ')

/** Font files, which must stay files: the policy's `font-src` falls back to `'self'`, not `data:`. */
const FONT_FILE = /\.(woff2?|ttf|otf)$/

/**
 * The core, which the dev server proxies `/api/` to, so the web app calls it on its own origin:
 * the core has no CORS configuration, and the stand-in session signs in only a request whose
 * `Host` is loopback and whose `Sec-Fetch-Site` is absent, `same-origin` or `none` (ADR-147,
 * ADR-148). The proxy forwards the browser's headers unchanged, `Sec-Fetch-Site` among them, and
 * keeps its `Host` because `changeOrigin` stays off. `just core-run`'s core listens on this default;
 * the Compose web container sets the `core` service's address instead (ADR-151). An empty value
 * counts as unset.
 */
const CORE_URL = process.env.DISPATCHFLOW_CORE_URL || 'http://127.0.0.1:8080'

/**
 * The tiles service, which serves the map's files that `just data` builds. The dev server
 * and `vite preview` proxy `/map/` to it with the prefix removed, so the browser loads
 * `/map/israel.pmtiles`, `/map/fonts/…` and `/map/sprites/…` from the app's own origin and the
 * policy's `'self'` covers them. The service publishes this default on the laptop; the Compose web
 * container sets the service's address. An empty value counts as unset.
 */
const TILES_URL = process.env.DISPATCHFLOW_TILES_URL || 'http://127.0.0.1:8090'
const MAP_PREFIX = /^\/map/

/**
 * The web app's release, its `package.json` version, which every call to the core sends as
 * `X-App-Version` (ADR-082, ADR-161): read when the app is built, so the bundle carries one
 * constant.
 */
const APP_VERSION: string = JSON.parse(
  readFileSync(new URL('./package.json', import.meta.url), 'utf8'),
).version

/**
 * How long one test may run before Vitest fails it as hung. Vitest's default of 5 s failed the
 * form tests on a slower laptop when the whole suite ran at once: they type key by key into
 * Mantine fields and take up to about 3 s on a fast machine. A hung test still fails, by name.
 */
const TEST_TIMEOUT_MS = 10_000

/** The versioned contracts, outside the workspace. */
const CONTRACTS_FOLDER = fileURLToPath(new URL('../../../contracts', import.meta.url))

export default defineConfig({
  plugins: [react()],
  define: {
    __APP_VERSION__: JSON.stringify(APP_VERSION),
  },
  server: {
    // Vite's own default answers CORS for any localhost origin, so a page on another local port
    // could read the proxied core's answers. The app calls only its own origin, so it needs none.
    cors: false,
    // Vite's own default, and the contract, which contractTable.ts reads: without it a test that
    // Vitest has in its cache is refused the file as soon as the contract changes.
    fs: { allow: [searchForWorkspaceRoot(import.meta.dirname), CONTRACTS_FOLDER] },
    proxy: {
      // An object, never the string shorthand `'/api/': CORE_URL`, which turns `changeOrigin` on.
      '/api/': { target: CORE_URL },
      '/map/': { target: TILES_URL, rewrite: (path) => path.replace(MAP_PREFIX, '') },
    },
  },
  build: {
    // Vite would inline a file under 4 KB as a data: URI, and the browser would refuse it as a
    // font. No Heebo subset is that small today (the smallest is 12 KB); this keeps a smaller one a
    // file.
    assetsInlineLimit: (filePath) => (FONT_FILE.test(filePath) ? false : undefined),
  },
  preview: {
    headers: {
      'Content-Security-Policy': CONTENT_SECURITY_POLICY,
    },
  },
  test: {
    environment: 'jsdom',
    setupFiles: ['./src/test/setup.ts'],
    testTimeout: TEST_TIMEOUT_MS,
    // Vitest gives every stylesheet as empty but these: the two that themeContrast.test.ts reads, and
    // a component's own where a test asks for its text with `?inline`, which adds none to the page.
    css: {
      include: [/src\/styles\/theme\.css/, /@mantine\/core\/styles\.css/, /\.module\.css\?inline$/],
    },
    // Far from Israel and from UTC, where CI runs, so a date or time read in the computer's zone
    // rather than Israel's fails on every computer, an Israeli one included (ADR-088).
    env: { TZ: 'America/New_York' },
  },
})
