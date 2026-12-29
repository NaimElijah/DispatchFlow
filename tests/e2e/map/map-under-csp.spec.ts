import { expect, test } from '@playwright/test'
import { expectMapDrawn, isMapDrawn, openPlanningMap } from './planningMap.ts'

/** The policy with one worker source: ADR-069's, with `connect-src` naming only our own origin
 * until GlitchTip's address is chosen (ADR-079). */
const policyWithWorkersFrom = (workerSource: string) =>
  [
    "default-src 'self'",
    "img-src 'self' blob: data:",
    "connect-src 'self'",
    `worker-src ${workerSource}`,
    "frame-ancestors 'none'",
    "base-uri 'none'",
    "form-action 'self'",
    "object-src 'none'",
  ].join('; ')

/** The policy the web app is served under, as ADR-232 amends ADR-069's. */
const POLICY = policyWithWorkersFrom("'self'")

/** ADR-069's first policy, which lets no worker start from a file of ours. */
const POLICY_BEFORE_ADR_232 = policyWithWorkersFrom('blob:')

/** A component library's injected styles, which are ADR-069's app-wide check, not the map's. */
const STYLE_DIRECTIVES: readonly string[] = ['style-src-elem', 'style-src-attr']

test('GivenTheProductionBuildUnderThePolicy_WhenTheMapLoads_ThenNoMapDirectiveIsViolated', async ({
  page,
}, testInfo) => {
  const map = await openPlanningMap(page, POLICY)
  await expectMapDrawn(page, map)

  const isStyle = ({ effectiveDirective }: { effectiveDirective: string }) =>
    STYLE_DIRECTIVES.includes(effectiveDirective)
  for (const { effectiveDirective, blockedURI } of map.violations.filter(isStyle)) {
    testInfo.annotations.push({
      type: 'style violation, for the app-wide check',
      description: `${effectiveDirective}: ${blockedURI}`,
    })
  }
  expect(map.violations.filter((violation) => !isStyle(violation))).toEqual([])
})

test('GivenTheProductionBuildUnderThePolicy_WhenTheMapLoads_ThenEveryRequestStaysOnOurOrigin', async ({
  page,
}) => {
  const map = await openPlanningMap(page, POLICY)
  await expectMapDrawn(page, map)

  // The browser refuses a request the policy forbids before it counts as one, so a file asked of
  // another host shows only as a violation. One of those may name no URL, such as `inline`.
  const refusedUrls = map.violations
    .map(({ blockedURI }) => blockedURI)
    .filter((blocked) => URL.canParse(blocked))
  const ourOrigin = new URL(page.url()).origin
  expect(
    [...map.requestedUrls, ...refusedUrls].filter((url) => new URL(url).origin !== ourOrigin),
  ).toEqual([])
})

test('GivenTheMapLoaded_WhenLookingAtIt_ThenTheOpenStreetMapAttributionShows', async ({ page }) => {
  await expectMapDrawn(page, await openPlanningMap(page, POLICY))

  await expect(page.getByRole('link', { name: 'OpenStreetMap' })).toBeVisible()
})

test('GivenTheMapLoaded_WhenLookingAtIt_ThenPoweredByEsriShowsBesideIt', async ({ page }) => {
  await expectMapDrawn(page, await openPlanningMap(page, POLICY))

  const credits = page.getByText('Powered by Esri')
  await expect(credits).toBeVisible()
  await expect(credits.getByRole('link', { name: 'OpenStreetMap' })).toBeVisible()
})

test('GivenAPolicyWithOnlyBlobWorkers_WhenTheMapLoads_ThenAWorkerSrcViolationIsRecorded', async ({
  page,
}) => {
  const map = await openPlanningMap(page, POLICY_BEFORE_ADR_232)

  await expect
    .poll(() => map.violations.map(({ effectiveDirective }) => effectiveDirective))
    .toContain('worker-src')
  // The control of `expectMapDrawn`: with no worker the page is up, and the map is not drawn.
  await expect(page.getByText('Powered by Esri')).toBeVisible()
  expect(await isMapDrawn(page, map)).toBe(false)
})

test('GivenThePreviewServer_WhenItServesThePage_ThenItSendsThePolicyTestedHere', async ({
  request,
}) => {
  const page = await request.get('/')

  expect(page.headers()['content-security-policy']).toBe(POLICY)
})

test('GivenThePreviewServer_WhenTheMapStartsItsWorker_ThenTheWorkersFileCarriesThePolicyToo', async ({
  page,
}) => {
  const map = await openPlanningMap(page, POLICY)
  await expectMapDrawn(page, map)

  // A worker started from a file obeys the policy of that file's response, not the page's.
  expect(map.workerPolicies).toEqual([POLICY])
})
