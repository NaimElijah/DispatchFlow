/**
 * What a card or a badge says by its colour: nothing (`plain`), that something is in order
 * (`good`), that it needs a look (`warning`), or that it was refused or left out (`refused`). The
 * words inside always say it too, never the colour alone (NFR-46).
 */
export type Tone = 'plain' | 'good' | 'warning' | 'refused'
