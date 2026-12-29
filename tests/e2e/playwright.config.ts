import { defineConfig, devices } from '@playwright/test'

/** The port of this suite's own server, apart from the 4173 that `pnpm run preview` takes. */
const PREVIEW_PORT = 4187
const PREVIEW_ORIGIN = `http://127.0.0.1:${PREVIEW_PORT}`

/**
 * An address nothing listens on. The preview server proxies `/api/` and `/map/` to it, so a call a
 * test forgot to answer fails, and never reaches a core, with its database, that runs on the laptop.
 */
const NOWHERE = 'http://127.0.0.1:9'

/**
 * The browser tests. Each suite is a project of its own, and a recipe names the one it runs, since
 * a suite may need what another doesn't: `map` needs only the web app's production build, which
 * `just e2e-check` makes first.
 */
export default defineConfig({
  forbidOnly: Boolean(process.env.CI),
  // A test that passes only when run again is a broken test.
  retries: 0,
  reporter: 'list',
  use: {
    baseURL: PREVIEW_ORIGIN,
    trace: 'retain-on-failure',
  },
  projects: [
    {
      name: 'map',
      testDir: 'map',
      use: { ...devices['Desktop Chrome'] },
    },
  ],
  webServer: {
    command: `pnpm --dir ../../src/frontend/web exec vite preview --host 127.0.0.1 --port ${PREVIEW_PORT} --strictPort`,
    url: PREVIEW_ORIGIN,
    // One already there may serve an older build.
    reuseExistingServer: false,
    env: { DISPATCHFLOW_CORE_URL: NOWHERE, DISPATCHFLOW_TILES_URL: NOWHERE },
  },
})
