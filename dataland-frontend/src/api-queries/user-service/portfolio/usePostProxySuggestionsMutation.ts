import { useMutation, type UseMutationReturnType } from '@tanstack/vue-query';
import { useApiClient } from '@/utils/useApiClient.ts';
import type { ProxySuggestionsResponse } from '@clients/userservice';

export interface PostProxySuggestionsVariables {
  portfolioId: string;
}

/**
 * Vue Query mutation hook that requests proxy suggestions for a portfolio. The endpoint only returns suggestions that
 * have no decision yet. It may answer with HTTP 503 if the search did not finish in time; the search then continues in
 * the background and the consumer is expected to retry. Nothing is invalidated, as the request does not change data.
 *
 * @returns Mutation result resolving to the {@link ProxySuggestionsResponse}.
 */
export function usePostProxySuggestionsMutation(): UseMutationReturnType<
  ProxySuggestionsResponse,
  Error,
  PostProxySuggestionsVariables,
  unknown
> {
  const apiClientProvider = useApiClient();

  return useMutation({
    mutationFn: async ({ portfolioId }: PostProxySuggestionsVariables) => {
      const response = await apiClientProvider.apiClients.portfolioController.postProxySuggestions(portfolioId);
      return response.data;
    },
  });
}
