// Every commit message, and every pull request title, which a squash merge makes the commit on dev,
// is a Conventional Commit whose first line is under 72 characters (.claude/CLAUDE.md, ADR-182).
// The body explains why at whatever length it needs, so its lines have no limit here.
export default {
  extends: ['@commitlint/config-conventional'],
  rules: {
    'header-max-length': [2, 'always', 71],
    'body-max-line-length': [0],
    'footer-max-line-length': [0],
  },
}
