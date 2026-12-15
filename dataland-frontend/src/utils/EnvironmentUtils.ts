export const PRODUCTION_HOSTNAME = 'dataland.com';

/**
 * Checks whether the given hostname belongs to the production environment of Dataland.
 * @param hostname the hostname to check, defaults to the hostname of the current page
 * @returns true if the hostname is the production domain, false otherwise
 */
export function isProductionEnvironment(hostname: string = globalThis.location.hostname): boolean {
  return hostname.toLowerCase() === PRODUCTION_HOSTNAME;
}
