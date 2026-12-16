import { computed, onBeforeUnmount, ref, toValue, type ComputedRef, type MaybeRefOrGetter, type Ref } from 'vue';
import { isAxiosError } from 'axios';
import {
  type PortfolioProxySuggestion,
  type ProxyCompanyReplacementDecisionUpload,
  type ProxyCompanyReplacementDecisionEnum,
} from '@clients/userservice';
import { usePostProxySuggestionsMutation } from '@/api-queries/user-service/portfolio/usePostProxySuggestionsMutation.ts';
import { usePostProxySuggestionDecisionsMutation } from '@/api-queries/user-service/portfolio/usePostProxySuggestionDecisionsMutation.ts';
import { useGetEnrichedPortfolioQuery } from '@/api-queries/user-service/portfolio/useGetEnrichedPortfolioQuery.ts';
import { usePostCompanyValidationQuery } from '@/api-queries/backend/company-data/usePostCompanyValidationQuery.ts';
import { getCountryNameFromCountryCode } from '@/utils/CountryCodeConverter.ts';
import {
  buildProxyPairKey,
  buildProxyRow,
  type ProxyCompanyDisplayInfo,
  type ProxyDecisionRow,
} from '@/components/resources/portfolio/proxy/ProxySuggestionTypes.ts';

export type ProxySuggestionsFlowState = 'loading' | 'review' | 'applied' | 'allDone' | 'error';

export const PROXY_SUGGESTIONS_RETRY_DELAY_MS = 2000;
const HTTP_SERVICE_UNAVAILABLE = 503;

export interface ProxySuggestionsFlow {
  state: Ref<ProxySuggestionsFlowState>;
  errorMessage: Ref<string>;
  applyErrorMessage: Ref<string>;
  isApplying: Ref<boolean>;
  reviewRows: ComputedRef<ProxyDecisionRow[]>;
  appliedRows: ComputedRef<ProxyDecisionRow[]>;
  pastDecisionRows: ComputedRef<ProxyDecisionRow[]>;
  selections: Ref<Record<string, ProxyCompanyReplacementDecisionEnum>>;
  numberOfReviewed: ComputedRef<number>;
  numberOfRemaining: ComputedRef<number>;
  setSelection: (row: ProxyDecisionRow, decision: ProxyCompanyReplacementDecisionEnum) => void;
  load: () => Promise<void>;
  apply: () => Promise<void>;
  continueReview: () => void;
}

/**
 * Composable that drives the proxy suggestion flow of a portfolio: loading the suggestions (retrying while the search
 * is still running), collecting one decision per suggestion, submitting the decisions and providing the data of the
 * summary and of the overview of past decisions.
 *
 * @param portfolioId the id of the portfolio to review
 * @param retryDelayMs the delay between two requests while the backend search is still running
 * @returns the state and the actions of the flow
 */
export function useProxySuggestionsFlow(
  portfolioId: MaybeRefOrGetter<string>,
  retryDelayMs: number = PROXY_SUGGESTIONS_RETRY_DELAY_MS
): ProxySuggestionsFlow {
  const state = ref<ProxySuggestionsFlowState>('loading');
  const errorMessage = ref('');
  const applyErrorMessage = ref('');
  const isApplying = ref(false);
  const suggestions = ref<PortfolioProxySuggestion[]>([]);
  const appliedDecisions = ref<ProxyCompanyReplacementDecisionUpload[]>([]);
  const selections = ref<Record<string, ProxyCompanyReplacementDecisionEnum>>({});
  let isDisposed = false;
  let isLoadRunning = false;

  const suggestionsMutation = usePostProxySuggestionsMutation();
  const decisionsMutation = usePostProxySuggestionDecisionsMutation();
  const { data: enrichedPortfolio } = useGetEnrichedPortfolioQuery(computed(() => toValue(portfolioId)));

  const pastDecisions = computed(() =>
    (enrichedPortfolio.value?.proxyCompanyReplacements ?? []).filter((replacement) => !!replacement.decision)
  );

  const identifiersToResolve = computed<string[]>(() => {
    const ids = new Set<string>();
    const collect = (entry: { proxiedCompanyId: string; proxyCompanyId: string }): void => {
      ids.add(entry.proxiedCompanyId);
      ids.add(entry.proxyCompanyId);
    };
    suggestions.value.forEach(collect);
    appliedDecisions.value.forEach(collect);
    pastDecisions.value.forEach(collect);
    return Array.from(ids).sort();
  });
  const { data: validationResults } = usePostCompanyValidationQuery({ identifiers: identifiersToResolve });

  const companyInfoById = computed(() => {
    const map = new Map<string, ProxyCompanyDisplayInfo>();
    for (const result of validationResults.value ?? []) {
      const info = result.companyInformation;
      if (info) {
        map.set(info.companyId, {
          companyId: info.companyId,
          companyName: info.companyName,
          country: getCountryNameFromCountryCode(info.countryCode) ?? info.countryCode,
        });
      }
    }
    return map;
  });

  const reviewRows = computed(() =>
    suggestions.value.map((suggestion) =>
      buildProxyRow(suggestion.proxiedCompanyId, suggestion.proxyCompanyId, companyInfoById.value)
    )
  );
  const appliedRows = computed(() =>
    appliedDecisions.value.map((decision) =>
      buildProxyRow(decision.proxiedCompanyId, decision.proxyCompanyId, companyInfoById.value, decision.decision)
    )
  );
  const pastDecisionRows = computed(() =>
    pastDecisions.value.map((decision) =>
      buildProxyRow(decision.proxiedCompanyId, decision.proxyCompanyId, companyInfoById.value, decision.decision)
    )
  );
  const numberOfReviewed = computed(
    () => reviewRows.value.filter((row) => selections.value[row.key] !== undefined).length
  );
  const numberOfRemaining = computed(() => reviewRows.value.length - numberOfReviewed.value);

  onBeforeUnmount(() => {
    isDisposed = true;
  });

  /**
   * Selects the given decision for a row, or clears the selection if the decision is already selected.
   * @param row the row to decide on
   * @param decision the decision that was clicked
   */
  function setSelection(row: ProxyDecisionRow, decision: ProxyCompanyReplacementDecisionEnum): void {
    const next = { ...selections.value };
    if (next[row.key] === decision) {
      delete next[row.key];
    } else {
      next[row.key] = decision;
    }
    selections.value = next;
  }

  /**
   * Waits for the given time.
   * @param ms the time to wait in milliseconds
   * @returns a promise that resolves after the given time
   */
  function sleep(ms: number): Promise<void> {
    return new Promise((resolve) => setTimeout(resolve, ms));
  }

  /**
   * Loads the open suggestions. While the backend answers with 503 (search still running) the request is repeated,
   * until the result arrives or the flow is disposed.
   */
  async function load(): Promise<void> {
    if (isLoadRunning) return;
    isLoadRunning = true;
    state.value = 'loading';
    errorMessage.value = '';
    try {
      while (!isDisposed) {
        try {
          const response = await suggestionsMutation.mutateAsync({ portfolioId: toValue(portfolioId) });
          if (isDisposed) return;
          suggestions.value = response.suggestions;
          selections.value = {};
          state.value = response.suggestions.length > 0 ? 'review' : 'allDone';
          return;
        } catch (error) {
          if (isAxiosError(error) && error.response?.status === HTTP_SERVICE_UNAVAILABLE) {
            await sleep(retryDelayMs);
            continue;
          }
          if (isDisposed) return;
          errorMessage.value = 'The proxy suggestions could not be loaded. Please try again.';
          state.value = 'error';
          return;
        }
      }
    } finally {
      isLoadRunning = false;
    }
  }

  /**
   * Submits all selected decisions. Rows without a selection stay open for later review.
   */
  async function apply(): Promise<void> {
    const decisions: ProxyCompanyReplacementDecisionUpload[] = reviewRows.value
      .filter((row) => selections.value[row.key] !== undefined)
      .map((row) => ({
        proxiedCompanyId: row.proxiedCompanyId,
        proxyCompanyId: row.proxyCompanyId,
        decision: selections.value[row.key]!,
      }));
    if (decisions.length === 0 || isApplying.value) return;
    isApplying.value = true;
    applyErrorMessage.value = '';
    try {
      await decisionsMutation.mutateAsync({ portfolioId: toValue(portfolioId), decisions });
      const appliedKeys = new Set(decisions.map((d) => buildProxyPairKey(d.proxiedCompanyId, d.proxyCompanyId)));
      suggestions.value = suggestions.value.filter(
        (s) => !appliedKeys.has(buildProxyPairKey(s.proxiedCompanyId, s.proxyCompanyId))
      );
      appliedDecisions.value = decisions;
      selections.value = {};
      state.value = 'applied';
    } catch {
      applyErrorMessage.value = 'The decisions could not be saved. Please try again.';
    } finally {
      isApplying.value = false;
    }
  }

  /**
   * Leaves the summary and continues with the remaining suggestions, or shows the "all done" page.
   */
  function continueReview(): void {
    state.value = suggestions.value.length > 0 ? 'review' : 'allDone';
  }

  return {
    state,
    errorMessage,
    applyErrorMessage,
    isApplying,
    reviewRows,
    appliedRows,
    pastDecisionRows,
    selections,
    numberOfReviewed,
    numberOfRemaining,
    setSelection,
    load,
    apply,
    continueReview,
  };
}
