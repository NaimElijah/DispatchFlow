/**
 * How long a search box waits after the last key, so a word typed without a pause costs one call.
 */
export const SEARCH_DELAY_MS = 300

/** The longest text a search takes: the address's length (ADR-106), as the contract caps it. */
const SEARCH_TEXT_LENGTH = 200

/** The control characters the contract refuses in a search, such as a pasted tab. */
// eslint-disable-next-line no-control-regex -- these are exactly the characters the contract refuses
const CONTROL_CHARACTERS = /[\u0000-\u001f\u007f-\u009f]/g

/**
 * The text as the contract takes it: a control character, such as a pasted tab, reads as a space,
 * and what runs past the address's length is cut off, so a search never answers 400 for its text.
 * Empty when there is nothing to search for.
 */
export function toSearchText(typed: string): string {
  return typed.replace(CONTROL_CHARACTERS, ' ').trim().slice(0, SEARCH_TEXT_LENGTH)
}
