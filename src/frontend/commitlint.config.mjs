// The rules commitlint holds commit messages and pull request titles to: a Conventional Commit
// whose first line is under 72 characters (.claude/CLAUDE.md, ADR-182). A squash merge makes a
// title the commit on dev, so pr-title.yml checks it with the " (#<number>)" that GitHub adds
// (ADR-183); it skips Dependabot's. The body explains why at whatever length it needs, so its lines
// have no limit here.
export default {
  extends: ['@commitlint/config-conventional'],
  rules: {
    'header-max-length': [2, 'always', 71],
    'body-max-line-length': [0],
    'footer-max-line-length': [0],
  },
}
