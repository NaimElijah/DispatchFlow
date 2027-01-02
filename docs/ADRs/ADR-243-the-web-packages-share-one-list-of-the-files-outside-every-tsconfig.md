# ADR-243: The web packages share one list of the files outside every tsconfig

- **Status:** Accepted
- **Date:** 2027-01-02

## Context

ESLint reads the types through typescript-eslint's project service, which refuses a `.ts` file that
no tsconfig includes unless a list allows it. Two files need that: `generate.ts` in
`packages/api-client` and `vitest.config.ts` in `packages/formatters`. [ADR-161] decision 7 has each
package give its own list to `typeChecked`.

The commit hook lints every staged file of the web app and the packages in one run ([ADR-182]
decision 7). The project service is made once per run, so the first file's package sets the list for
all. A commit that holds both files was refused, in either order, and so was one that holds
`vitest.config.ts` after another package's file:

```
…/vitest.config.ts was not found by the project service. Consider either including it in the
tsconfig.json or including it in allowDefaultProject.
allowDefaultProject is set to ["generate.ts"], which does not match 'vitest.config.ts'.
```

`just web-check` never showed it, since it lints each package in a run of its own.

## Decision

Decided on 2027-01-02. This amends [ADR-161] decision 7, whose other parts stand.

1. **`@dispatchflow/eslint-config` holds the one list,** `OUTSIDE_EVERY_TSCONFIG`, with each file by
   its exact name.
2. **`typeChecked` takes only the package's folder.** A package with a new file outside every
   tsconfig adds its name to the list.
3. **`toolchain.yml` commits both files together** through the installed hooks, on Windows and
   macOS.

## Consequences

- **Easy:** a commit may change files of any packages, in any order.
- **Easy:** the hook still lints in one run.
- **Hard:** a name in the list is outside every tsconfig in every package. A package whose tsconfig
  includes a `vitest.config.ts` or a `generate.ts` fails its own lint until one of the two changes.
- **Cost:** in a hook's run, the two files are read with the compiler options of the first package's
  `tsconfig.json`. The one rule that reads the types looks at `switch`, which neither file has.

## Alternatives considered

- **A run of ESLint per package in the hook.** Rejected: it needs a loop in `lefthook.yml` that
  sorts the staged files by package, and a commit to several packages would start ESLint several
  times.
- **Each file in its package's own `tsconfig.json`.** Rejected: for `vitest.config.ts` it would bring
  Node's types into the formatters' sources, where a use of `process` fails today and would then
  pass. `generate.ts` could join at no cost we found, and would then be type-checked, but the list
  is needed for the other file anyway.
- **A tsconfig for each of the two files,** as the web app has for `vite.config.ts`. Rejected: one
  more file in each package, for a file that only a tool runs.
- **`*.config.ts` in the list.** Rejected for the reason [ADR-161] gives: the web app's
  `tsconfig.node.json` includes `vite.config.ts`.

## Revisit when

- A package needs one of these names inside its tsconfig.
- typescript-eslint keeps a project service per configuration.

[ADR-161]: ADR-161-the-apps-client-is-generated-before-every-check-never-committed-from-the-frozen-pair-pinned.md
[ADR-182]: ADR-182-mise-installs-every-toolchain-and-git-hooks-check-each-commit.md
