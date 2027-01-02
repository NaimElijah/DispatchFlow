/**
 * The Zod 4 schemas of the apps' forms (TS §10, TS §12): the building blocks every form's schema is
 * made of, and each form's own schema beside them, the fleet's in `fleet/`. The web app uses them;
 * the phone app takes them once it joins the workspace. A schema checks shape for quick feedback
 * and raises a code, the server's or the app's own, never a message, so the app translates every
 * refusal from `@dispatchflow/i18n`; the server stays the authority on every rule. It also gives
 * `z`, Zod set never to compile code at run time, which ADR-069's policy refuses: an app takes Zod
 * from here.
 *
 * @module @dispatchflow/schemas
 */
export { depotSchema, type DepotFormValues, type ParsedDepot } from './fleet/depot.ts'
export { driverSchemaFor, type DriverFormValues, type ParsedDriver } from './fleet/driver.ts'
export { exampleSchema, type ExampleFormValues } from './example.ts'
export {
  choice,
  localDate,
  MINUTES_IN_A_DAY,
  optionalNumber,
  optionalPhoneNumber,
  optionalText,
  optionalTimeWindow,
  phoneNumber,
  requiredText,
  serviceTimeMinutes,
  timeOfDay,
  timeWindow,
  volumeLitres,
  weightKg,
  wholeNumber,
  withoutDirectionMarks,
} from './fields.ts'
export { placeOrderSchema, PRIORITY, type PlaceOrderFormValues } from './placeOrder.ts'
export { registerCustomerSchema, type RegisterCustomerFormValues } from './registerCustomer.ts'
export {
  addShiftSchema,
  NO_VEHICLE,
  rosterRowSchemaFor,
  type AddShiftFormValues,
  type RosterRowFormValues,
} from './fleet/rosterRow.ts'
export { refusal, refusalOf, schemaCodes, type SchemaCode, type SchemaRefusal } from './refusals.ts'
export { z } from './zod.ts'
export { vehicleSchema, type ParsedVehicle, type VehicleFormValues } from './fleet/vehicle.ts'
