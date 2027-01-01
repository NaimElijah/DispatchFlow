import type { FieldPath, FieldValues } from 'react-hook-form'
import { z } from '@dispatchflow/schemas'
import type { Problem, ProblemItem } from '@dispatchflow/api-client'

/**
 * Names the field a rule's refusal belongs on when the core named none. The core names the field of
 * a refused text or phone in the refusal's `field` param (ADR-215), so a form maps only the other
 * codes it knows, such as `DATE_FULL` to `date`.
 */
export type FieldFor<TValues extends FieldValues> = (
  code: string,
  params: Readonly<Record<string, unknown>>,
) => FieldPath<TValues> | undefined

/** A refusal that sits on one of the form's fields. */
export interface FieldRefusal<TValues extends FieldValues> {
  readonly path: FieldPath<TValues>
  readonly code: string
  readonly params: Readonly<Record<string, unknown>>
}

/** Where a refusal's parts go: onto the form's fields, or into its error summary. */
export interface WhereProblemShows<TValues extends FieldValues> {
  readonly onFields: readonly FieldRefusal<TValues>[]
  /** The items no field shows, which the summary lists. */
  readonly items: readonly ProblemItem[]
  /** Whether the refusal's own code went onto a field, so the summary need not repeat it. */
  readonly onField: boolean
}

const POINTER_ESCAPES = /~[01]/g

/**
 * Reads an RFC 6901 JSON Pointer as the keys it walks: `/stops/0/name` is `stops`, `0`, `name`.
 * The empty pointer names the whole body, which is no field.
 */
function parseJsonPointer(pointer: string): string[] | undefined {
  if (!pointer.startsWith('/')) {
    return undefined
  }
  return pointer
    .slice(1)
    .split('/')
    .map((key) => key.replace(POINTER_ESCAPES, (escape) => (escape === '~1' ? '/' : '~')))
}

/** The schema beneath wrappers that change no shape: optional, nullable, defaulted, piped. */
function unwrapSchema(schema: z.ZodType): z.ZodType {
  if (schema instanceof z.ZodOptional || schema instanceof z.ZodNullable) {
    return unwrapSchema(schema.unwrap() as z.ZodType)
  }
  if (schema instanceof z.ZodDefault) {
    return unwrapSchema(schema.unwrap() as z.ZodType)
  }
  if (schema instanceof z.ZodPipe) {
    return unwrapSchema(schema.in as z.ZodType)
  }
  return schema
}

const ARRAY_INDEX = /^(0|[1-9]\d*)$/

function findChildSchema(schema: z.ZodType, key: string): z.ZodType | undefined {
  const inner = unwrapSchema(schema)
  if (inner instanceof z.ZodObject) {
    return Object.hasOwn(inner.shape, key) ? (inner.shape[key] as z.ZodType) : undefined
  }
  if (inner instanceof z.ZodArray && ARRAY_INDEX.test(key)) {
    return inner.element as z.ZodType
  }
  return undefined
}

/**
 * The form's field that these keys walk to, when its schema has one there; the keys join as the
 * form's path. A list is no field: no field shows a refusal of the list as a whole, such as one
 * with too many stops, so it goes to the summary.
 */
function findFieldByKeys<TValues extends FieldValues>(
  schema: z.ZodType,
  keys: readonly string[],
): FieldPath<TValues> | undefined {
  let node: z.ZodType | undefined = schema
  for (const key of keys) {
    node = findChildSchema(node, key)
    if (node === undefined) {
      return undefined
    }
  }
  if (unwrapSchema(node) instanceof z.ZodArray) {
    return undefined
  }
  // The schema's keys are the form's, so a path the schema has is one of the form's fields.
  return keys.join('.') as FieldPath<TValues>
}

/**
 * Decides where each part of a refusal shows. A 400's item goes onto the field its pointer names,
 * when the form's schema has that field. A rule's refusal goes onto the field its `field` param
 * names, when the schema has it, else onto the one `fieldFor` names. What lands on no field stays
 * for the error summary, which also shows the refusal's own words.
 *
 * @param problem the core's refusal
 * @param schema the form's schema, whose keys are the request body's
 * @param fieldFor the form's map from a rule's code to its field, when it has one
 */
export function decideWhereProblemShows<TValues extends FieldValues>(
  problem: Problem,
  schema: z.ZodType,
  fieldFor?: FieldFor<TValues>,
): WhereProblemShows<TValues> {
  const findFieldForRefusal = (
    code: string,
    params: Readonly<Record<string, unknown>>,
  ): FieldPath<TValues> | undefined => {
    const named =
      typeof params.field === 'string'
        ? findFieldByKeys<TValues>(schema, [params.field])
        : undefined
    return named ?? fieldFor?.(code, params)
  }
  const findFieldForItem = (item: ProblemItem): FieldPath<TValues> | undefined => {
    if (item.pointer !== undefined) {
      const keys = parseJsonPointer(item.pointer)
      return keys === undefined ? undefined : findFieldByKeys<TValues>(schema, keys)
    }
    return item.parameter === undefined
      ? findFieldForRefusal(item.code, item.params ?? {})
      : undefined
  }

  if (problem.errors === undefined) {
    const path = findFieldForRefusal(problem.code, problem.params)
    return path === undefined
      ? { onFields: [], items: [], onField: false }
      : {
          onFields: [{ path, code: problem.code, params: problem.params }],
          items: [],
          onField: true,
        }
  }

  const onFields: FieldRefusal<TValues>[] = []
  const items: ProblemItem[] = []
  for (const item of problem.errors) {
    const path = findFieldForItem(item)
    if (path === undefined) {
      items.push(item)
    } else {
      onFields.push({ path, code: item.code, params: item.params ?? {} })
    }
  }
  return { onFields, items, onField: false }
}
