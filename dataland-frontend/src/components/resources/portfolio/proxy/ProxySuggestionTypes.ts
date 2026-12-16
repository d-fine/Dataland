import { ProxyCompanyReplacementDecisionEnum } from '@clients/userservice';

export interface ProxyCompanyDisplayInfo {
  companyId: string;
  companyName: string;
  country: string;
}

export interface ProxyDecisionRow {
  key: string;
  proxiedCompanyId: string;
  proxyCompanyId: string;
  companyName: string;
  country: string;
  proxyName: string;
  proxyCountry: string;
  decision?: ProxyCompanyReplacementDecisionEnum;
}

export const PROXY_DECISION_LABELS: Record<ProxyCompanyReplacementDecisionEnum, string> = {
  [ProxyCompanyReplacementDecisionEnum.AcceptedReplace]: 'Replaced with proxy',
  [ProxyCompanyReplacementDecisionEnum.Rejected]: 'Kept original',
  [ProxyCompanyReplacementDecisionEnum.AcceptedAdd]: 'Kept original and added proxy',
};

export const PROXY_DECISION_SEVERITIES: Record<ProxyCompanyReplacementDecisionEnum, 'warn' | 'secondary' | 'success'> =
  {
    [ProxyCompanyReplacementDecisionEnum.AcceptedReplace]: 'warn',
    [ProxyCompanyReplacementDecisionEnum.Rejected]: 'secondary',
    [ProxyCompanyReplacementDecisionEnum.AcceptedAdd]: 'success',
  };

/**
 * Builds the key that identifies a proxied/proxy pair.
 * @param proxiedCompanyId the id of the original company
 * @param proxyCompanyId the id of the proxy company
 * @returns the unique key of the pair
 */
export function buildProxyPairKey(proxiedCompanyId: string, proxyCompanyId: string): string {
  return `${proxiedCompanyId}|${proxyCompanyId}`;
}

/**
 * Builds a table row for a proxied/proxy pair using the loaded company information.
 * Companies whose information could not be loaded are displayed by their id.
 * @param proxiedCompanyId the id of the original company
 * @param proxyCompanyId the id of the proxy company
 * @param infoById the loaded company information by company id
 * @param decision the decision made for the pair, if any
 * @returns the row to display
 */
export function buildProxyRow(
  proxiedCompanyId: string,
  proxyCompanyId: string,
  infoById: Map<string, ProxyCompanyDisplayInfo>,
  decision?: ProxyCompanyReplacementDecisionEnum | null
): ProxyDecisionRow {
  const proxied = infoById.get(proxiedCompanyId);
  const proxy = infoById.get(proxyCompanyId);
  return {
    key: buildProxyPairKey(proxiedCompanyId, proxyCompanyId),
    proxiedCompanyId,
    proxyCompanyId,
    companyName: proxied?.companyName ?? proxiedCompanyId,
    country: proxied?.country ?? '',
    proxyName: proxy?.companyName ?? proxyCompanyId,
    proxyCountry: proxy?.country ?? '',
    decision: decision ?? undefined,
  };
}
