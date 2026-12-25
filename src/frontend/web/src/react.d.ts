import type {} from 'react'

// Adds the HTML standard's `writingsuggestions`, which @types/react 19.3.4 lacks. React passes it
// to the page as it is written. Delete this file once @types/react knows the attribute.
declare module 'react' {
  // eslint-disable-next-line @typescript-eslint/no-unused-vars -- must repeat React's own `T` to merge
  interface FormHTMLAttributes<T> {
    writingsuggestions?: 'true' | 'false' | undefined
  }
}
