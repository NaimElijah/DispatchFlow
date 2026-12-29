import indexPage from '../index.html?raw'
import { expect, test } from 'vitest'

/**
 * The files of `public/`, which Vite copies to the build's root as they are, by the path the page
 * asks for them at: `/favicon.svg`, not `/public/favicon.svg`.
 */
const servedFromPublic = Object.keys(import.meta.glob('/public/**/*')).map((file) =>
  file.replace(/^\/public/, ''),
)

// The browser asks for `/favicon.ico` when the page names no icon, which answered 404 on every
// load (#532): the page names its icons, and each must be a file the build serves.
test('GivenTheIndexPage_WhenItsIconsAreRead_ThenEachLinksAFileThePublicFolderHolds', () => {
  const page = new DOMParser().parseFromString(indexPage, 'text/html')
  const icons = [...page.querySelectorAll<HTMLLinkElement>('link[rel="icon"]')].map((link) => ({
    href: link.getAttribute('href'),
    type: link.getAttribute('type'),
  }))

  expect(icons).toEqual([
    { href: '/favicon.svg', type: 'image/svg+xml' },
    { href: '/favicon-32.png', type: 'image/png' },
  ])
  for (const { href } of icons) {
    expect(servedFromPublic).toContain(href)
  }
})
