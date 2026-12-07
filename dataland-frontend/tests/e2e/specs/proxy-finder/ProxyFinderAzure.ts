import { describeIf } from '@e2e/support/TestUtility';
import { getBaseUrl } from '@e2e/utils/Cypress';
import { getAdminToken } from '@e2e/utils/Auth';

// The company service may research for up to 240s (see provider-azure.properties), the backend answers afterwards.
const proxySearchTimeoutInMs = 300_000;

interface BasicCompanyInformation {
  companyId: string;
}

interface ProxySuggestionResponse {
  companyId: string;
  proxyCompanyId: string;
  confidence: number;
  reasoning: string;
  sources: unknown[];
}

/**
 * Fetches the id of one company that exists on the deployed environment.
 * @param token the admin token
 * @returns the id of the first company
 */
function getOneCompanyId(token: string): Cypress.Chainable<string> {
  return cy
    .request<BasicCompanyInformation[]>({
      url: `${getBaseUrl()}/api/companies?chunkSize=1`,
      headers: { Authorization: `Bearer ${token}` },
    })
    .then((response) => {
      expect(response.body, 'the environment has to contain at least one company').to.have.length.greaterThan(0);
      return response.body[0].companyId;
    });
}

describeIf(
  'As a developer, I want to ensure that the proxy finder can do a real search with Azure OpenAI',
  {
    executionEnvironments: ['previewCd'],
  },
  () => {
    it('Requests a proxy suggestion for one company and checks that Azure OpenAI answered', () => {
      getAdminToken().then((token) => {
        getOneCompanyId(token).then((companyId) => {
          cy.request<ProxySuggestionResponse>({
            method: 'POST',
            url: `${getBaseUrl()}/api/company-proxies/${companyId}/proxy-suggestion`,
            headers: { Authorization: `Bearer ${token}` },
            failOnStatusCode: false,
            timeout: proxySearchTimeoutInMs,
          }).then((response) => {
            // 404 with the type invalid-proxy-suggestion is a valid answer of the LLM (e.g. no suitable proxy found).
            // It still proves that Azure OpenAI was reached. 503 means that the AI service failed or timed out.
            if (response.status === 200) {
              expect(response.body.companyId).to.eq(companyId);
              expect(response.body.proxyCompanyId).to.not.eq(companyId);
              expect(response.body.confidence).to.be.within(0, 1);
              expect(response.body.reasoning).to.not.be.empty;
            } else {
              expect(response.status, 'status of the proxy search').to.eq(404);
              expect(JSON.stringify(response.body)).to.contain('invalid-proxy-suggestion');
            }
          });
        });
      });
    });
  }
);
