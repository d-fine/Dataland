import { computed, toValue, type MaybeRefOrGetter } from 'vue';
import { useQuery, type UseQueryOptions, type UseQueryReturnType } from '@tanstack/vue-query';
import { useApiClient } from '@/utils/useApiClient.ts';
import { companyDataKeys } from '@/api-queries/backend/company-data/companyDataKeys.ts';
import type { CompanyIdentifierValidationResult } from '@clients/backend';

export interface PostCompanyValidationParams {
  identifiers: MaybeRefOrGetter<string[] | undefined>;
}

/**
 * Vue Query hook that validates a list of company identifiers (e.g. company ids or LEIs) in one request and returns
 * the basic company information for every identifier that could be resolved.
 * The request is a POST without side effects, therefore it is modelled as a query. The query is disabled while the
 * identifier list is missing or empty.
 *
 * @param {PostCompanyValidationParams} params - The identifiers to validate.
 * @param options - Optional query options (spread last, a passed `enabled` replaces the default).
 * @returns {UseQueryReturnType<CompanyIdentifierValidationResult[], Error>} Query result with the validation results.
 */
export function usePostCompanyValidationQuery(
  params: PostCompanyValidationParams,
  options?: Omit<UseQueryOptions<CompanyIdentifierValidationResult[], Error>, 'queryKey' | 'queryFn'>
): UseQueryReturnType<CompanyIdentifierValidationResult[], Error> {
  const apiClientProvider = useApiClient();
  const queryKey = computed(() => companyDataKeys.validation(toValue(params.identifiers)));

  return useQuery<CompanyIdentifierValidationResult[], Error>({
    queryKey,
    enabled: computed(() => (toValue(params.identifiers)?.length ?? 0) > 0),
    queryFn: async () => {
      const response = await apiClientProvider.backendClients.companyDataController.postCompanyValidation(
        toValue(params.identifiers) ?? []
      );
      return response.data;
    },
    ...options,
  });
}
