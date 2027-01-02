import { Burger } from '@mantine/core'
import { useDisclosure } from '@mantine/hooks'
import { createLink, Link, Outlet, useParams, useRouterState } from '@tanstack/react-router'
import { useId, type ComponentPropsWithRef } from 'react'
import { useTranslation } from 'react-i18next'
import logo from '../assets/logo.png'
import classes from './AppLayout.module.css'
import { areas, menuPlaceOf, type MenuPlace } from './areas.ts'
import { DeliveryDateControl } from './DeliveryDateControl.tsx'
import { LanguageSwitch } from './LanguageSwitch.tsx'

/**
 * Where the open address stands in the menu. One no route knows, which only the catch-all route
 * matched, stands nowhere, though it may begin as an area's does: `/plans/2026-02-30` is no plan.
 * Inside an area, a page that finds its subject missing keeps its area current, as any of the
 * area's pages does.
 */
function useMenuPlace(): MenuPlace {
  const address = useRouterState({
    select: (state) =>
      state.matches.some((match) => match.routeId === '/_shell/$')
        ? undefined
        : state.location.pathname,
  })
  return address === undefined ? { area: undefined, page: undefined } : menuPlaceOf(address)
}

interface MenuAnchorProps extends ComponentPropsWithRef<'a'> {
  /**
   * `page` on an item that opens the open page, `true` on the top bar's item of the open area when
   * that item opens another page, and nothing on the rest.
   */
  readonly current: 'page' | 'true' | undefined
}

/** A plain anchor marked current by the menu, not by the router, which knows no areas. */
function MenuAnchor({ current, children, ...props }: MenuAnchorProps) {
  return (
    <a {...props} className={classes.item} aria-current={current}>
      {children}
    </a>
  )
}

/** A menu item typed as the router's `Link`, whose address is checked against the routes. */
const MenuLink = createLink(MenuAnchor)

/**
 * The shell every page sits in: the top bar, a row of the open area's pages when it has several,
 * and a main area that gives its page the full remaining height, for the planning map (ADR-216).
 *
 * The bar holds the logo, the areas, the delivery date on a page whose address has one, and the
 * language switch. On a phone-sized screen the areas fold behind a menu button.
 *
 * The layout is this file's own CSS rather than Mantine's `AppShell`, which injects a `<style>`
 * element that ADR-069's Content Security Policy blocks (ADR-143).
 */
export function AppLayout() {
  const { t } = useTranslation('shell')
  const [menuOpen, menu] = useDisclosure(false)
  const navigationId = useId()
  const { area: openArea, page: openPage } = useMenuPlace()
  const { date } = useParams({ strict: false })

  return (
    <div className={classes.layout}>
      <header className={classes.bar}>
        <Burger
          hiddenFrom="sm"
          size="sm"
          opened={menuOpen}
          onClick={menu.toggle}
          aria-label={menuOpen ? t('navigation.close') : t('navigation.open')}
          aria-expanded={menuOpen}
          aria-controls={navigationId}
        />
        <Link to="/" className={classes.logoLink}>
          <img src={logo} alt={t('productName')} className={classes.logo} />
        </Link>
        <nav
          id={navigationId}
          aria-label={t('navigation.label')}
          className={classes.areas}
          data-open={menuOpen || undefined}
        >
          {areas.map((area) => (
            <MenuLink
              key={area.path}
              to={area.pages[0].to}
              current={area !== openArea ? undefined : openPage === area.pages[0] ? 'page' : 'true'}
              onClick={menu.close}
            >
              {t(`navigation.${area.label}`)}
            </MenuLink>
          ))}
        </nav>
        <div className={classes.tools}>
          {date !== undefined && <DeliveryDateControl date={date} />}
          <LanguageSwitch />
        </div>
      </header>
      {openArea !== undefined && openArea.pages.length > 1 && (
        <nav
          aria-label={t('navigation.pagesOf', { area: t(`navigation.${openArea.label}`) })}
          className={classes.pages}
        >
          {openArea.pages.map((page) => (
            <MenuLink
              key={page.to}
              to={page.to}
              current={page === openPage ? 'page' : undefined}
              onClick={menu.close}
            >
              {t(`navigation.${page.label}`)}
            </MenuLink>
          ))}
        </nav>
      )}
      <main className={classes.main}>
        <Outlet />
      </main>
    </div>
  )
}
