import { useMutation, useQueryClient, type UseMutationReturnType } from '@tanstack/vue-query';
import { useApiClient } from '@/utils/useApiClient.ts';
import { portfolioKeys } from '@/api-queries/user-service/portfolio/portfolioKeys.ts';
import type { BasePortfolio, ProxyCompanyReplacementDecisionUpload } from '@clients/userservice';

export interface PostProxySuggestionDecisionsVariables {
  portfolioId: string;
  decisions: ProxyCompanyReplacementDecisionUpload[];
}

/**
 * Vue Query mutation hook that submits decisions on proxy suggestions of a portfolio.
 * On success, the enriched portfolio query of the affected portfolio is invalidated.
 *
 * @returns Mutation result resolving to the updated {@link BasePortfolio}.
 */
export function usePostProxySuggestionDecisionsMutation(): UseMutationReturnType<
  BasePortfolio,
  Error,
  PostProxySuggestionDecisionsVariables,
  unknown
> {
  const queryClient = useQueryClient();
  const apiClientProvider = useApiClient();

  return useMutation({
    mutationFn: async ({ portfolioId, decisions }: PostProxySuggestionDecisionsVariables) => {
      const response = await apiClientProvider.apiClients.portfolioController.postProxySuggestionDecisions(
        portfolioId,
        decisions
      );
      return response.data;
    },
    onSuccess: async (_data, variables) => {
      await queryClient.invalidateQueries({ queryKey: portfolioKeys.enriched(variables.portfolioId) });
    },
  });
}
