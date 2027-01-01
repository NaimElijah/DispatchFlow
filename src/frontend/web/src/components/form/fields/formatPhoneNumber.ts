import { parsePhoneNumberFromString } from 'libphonenumber-js/min'

/** A number typed without a country code is Israeli. */
const PHONE_REGION = 'IL'

/**
 * A valid number as people write it: an Israeli one in its national form, `050-123-4567`, another
 * country's in its international form, whether it was typed or stored in E.164. Anything else stays
 * as it is, for a schema to refuse.
 *
 * @param phone a number as typed, or as the core stores it, such as `+972501234567`
 */
export function formatPhoneNumber(phone: string): string {
  // Never a number found inside a longer text, such as a pasted label with it: the schema refuses the
  // whole text, so showing the number alone would hide why.
  const parsed = parsePhoneNumberFromString(phone, {
    defaultCountry: PHONE_REGION,
    extract: false,
  })
  if (parsed === undefined || !parsed.isValid()) {
    return phone
  }
  return parsed.country === PHONE_REGION ? parsed.formatNational() : parsed.formatInternational()
}
