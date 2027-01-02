/**
 * DispatchFlow's shared ESLint flat configs, for ESLint 10 only. The phone app runs ESLint 9
 * through eslint-config-expo and keeps its own configuration until it joins the workspace (ADR-182).
 *
 * @module @dispatchflow/eslint-config
 */
import js from '@eslint/js'
import jsxA11yX from 'eslint-plugin-jsx-a11y-x'
import reactHooks from 'eslint-plugin-react-hooks'
import { reactRefresh } from 'eslint-plugin-react-refresh'
import { defineConfig } from 'eslint/config'
import globals from 'globals'
import tseslint from 'typescript-eslint'

/** What a writer of HTML into the page is told, whichever way it writes it. */
const HTML_SINK_MESSAGE =
  'Render text as text, or markup through react-i18next Trans: translations are not HTML-escaped, and text from a user or the server would become markup.'

/**
 * The `no-restricted-syntax` entries that refuse writing HTML into the page, which
 * {@link reactVite} sets. `no-restricted-syntax` takes one list, so a configuration that adds a
 * selector of its own spreads these into its list, or it would drop them.
 *
 * @type {readonly { selector: string, message: string }[]}
 */
export const htmlSinks = [
  "JSXAttribute[name.name='dangerouslySetInnerHTML']",
  "Property[key.name='dangerouslySetInnerHTML'], Property[key.value='dangerouslySetInnerHTML']",
  'AssignmentExpression > MemberExpression.left[property.name=/^(innerHTML|outerHTML)$/]',
  "CallExpression[callee.property.name='insertAdjacentHTML']",
  "CallExpression[callee.object.name='document'][callee.property.name=/^write(ln)?$/]",
].map((selector) => ({ selector, message: HTML_SINK_MESSAGE }))

/**
 * The rules for a React app that Vite bundles: ESLint's and typescript-eslint's recommended
 * rules, the rules of hooks, the Fast Refresh export rule, and jsx-a11y's recommended accessibility
 * rules, over every `.ts`, `.tsx` and `.jsx` file, with the browser's globals. jsx-a11y comes from
 * its eslint-community fork, `eslint-plugin-jsx-a11y-x`, as the original supports no ESLint after 9
 * (ADR-182); its rules are named `jsx-a11y-x/…`.
 *
 * These ways of writing HTML into the page are refused: `dangerouslySetInnerHTML` as an attribute
 * or as an object's key, an assignment to `innerHTML` or `outerHTML`, `insertAdjacentHTML`, and
 * `document.write`. The rule misses a computed property name, such as `element['innerHTML']`, and
 * any other API, such as `setHTMLUnsafe`. Translated text is not HTML-escaped
 * (React escapes what it renders as text), so markup built from it could carry a user's input into
 * the page. `no-restricted-syntax` takes one list: a later config that sets it replaces this one,
 * so it spreads {@link htmlSinks} into its own.
 */
export const reactVite = defineConfig({
  files: ['**/*.{ts,tsx,jsx}'],
  extends: [
    js.configs.recommended,
    tseslint.configs.recommended,
    reactHooks.configs.flat.recommended,
    // TanStack Router's createLink wraps a component as memo does, and returns a component.
    reactRefresh.configs.vite({ extraHOCs: ['createLink'] }),
    jsxA11yX.configs.recommended,
  ],
  languageOptions: {
    globals: globals.browser,
  },
  rules: {
    'no-restricted-syntax': ['error', ...htmlSinks],
  },
})

/**
 * ESLint's and typescript-eslint's recommended rules over every `.ts` file, for a shared package of
 * plain TypeScript: no React rules, and no browser or Node globals.
 */
export const typescript = defineConfig({
  files: ['**/*.ts'],
  extends: [js.configs.recommended, tseslint.configs.recommended],
})

/**
 * The `.ts` files that no tsconfig of their package includes, such as a `vitest.config.ts`. They are
 * read with the compiler options of a `tsconfig.json`, typescript-eslint's default project. A file a
 * tsconfig includes is never listed: typescript-eslint refuses one that is in both.
 *
 * Every package takes this one list. The commit hook lints the staged files of every package in one
 * run, and typescript-eslint keeps the first package's list for the whole run, so with a list each,
 * a commit to two packages could be refused (ADR-243).
 */
const OUTSIDE_EVERY_TSCONFIG = ['generate.ts', 'vitest.config.ts']

/**
 * The rules that read the types, over every `.ts` and `.tsx` file of the package or app whose
 * folder is given: typescript-eslint's project service gives each file its own tsconfig's types.
 * A configuration before it must parse those files with typescript-eslint's parser: `typescript`
 * parses only `.ts` files, so a package with `.tsx` files puts `reactVite` first.
 *
 * `switch-exhaustiveness-check` fails a `switch` over a union that misses one of its members, even
 * when it has a `default`, so a generated union's new `kind` can't fall through unseen (ADR-155,
 * Risk; ADR-161).
 *
 * @param {string} tsconfigRootDir the folder of the package's own `eslint.config.js`, its
 *     `import.meta.dirname`
 */
export function typeChecked(tsconfigRootDir) {
  return defineConfig({
    files: ['**/*.{ts,tsx}'],
    languageOptions: {
      parserOptions: {
        projectService: { allowDefaultProject: OUTSIDE_EVERY_TSCONFIG },
        tsconfigRootDir,
      },
    },
    rules: {
      '@typescript-eslint/switch-exhaustiveness-check': [
        'error',
        { considerDefaultExhaustiveForUnions: false, requireDefaultForNonUnion: false },
      ],
    },
  })
}

/** ESLint's recommended rules over every `.js` file that Node runs, with Node's globals. */
export const node = defineConfig({
  files: ['**/*.js'],
  extends: [js.configs.recommended],
  languageOptions: {
    globals: globals.node,
  },
})
