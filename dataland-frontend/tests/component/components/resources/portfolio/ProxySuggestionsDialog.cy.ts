import ProxySuggestionsDialog from '@/components/resources/portfolio/proxy/ProxySuggestionsDialog.vue';
import { minimalKeycloakMock } from '@ct/testUtils/Keycloak';
import {
  NotificationFrequency,
  type EnrichedPortfolio,
  type PortfolioProxySuggestion,
  type ProxyCompanyReplacement,
} from '@clients/userservice';

const portfolioId = 'portfolio-1';

const companyInformation: Record<string, { name: string; countryCode: string }> = {};

/**
 * Registers a company in the mocked company validation response.
 * @param id the company id
 * @param name the company name
 * @param countryCode the ISO country code
 */
function registerCompany(id: string, name: string, countryCode: string): void {
  companyInformation[id] = { name, countryCode };
}

/**
 * Creates the given number of suggestions and registers the companies belonging to them.
 * @param count number of suggestions
 * @returns the suggestions
 */
function createSuggestions(count: number): PortfolioProxySuggestion[] {
  return Array.from({ length: count }, (_, index) => {
    const number = String(index + 1).padStart(2, '0');
    registerCompany(`proxied-${number}`, `Original ${number}`, 'DE');
    registerCompany(`proxy-${number}`, `Proxy ${number}`, 'FR');
    return { proxiedCompanyId: `proxied-${number}`, proxyCompanyId: `proxy-${number}` };
  });
}

/**
 * Intercepts the company validation endpoint and answers using the registered companies.
 */
function interceptCompanyValidation(): void {
  cy.intercept('POST', '**/companies/validation', (req) => {
    const identifiers = req.body as string[];
    req.reply(
      identifiers.map((identifier) => {
        const info = companyInformation[identifier];
        return {
          identifier,
          companyInformation: info && {
            companyId: identifier,
            companyName: info.name,
            headquarters: 'City',
            countryCode: info.countryCode,
          },
        };
      })
    );
  }).as('validateCompanies');
}

/**
 * Intercepts the enriched portfolio endpoint.
 * @param proxyCompanyReplacements the replacements stored for the portfolio
 */
function interceptEnrichedPortfolio(proxyCompanyReplacements: ProxyCompanyReplacement[] = []): void {
  const portfolio: EnrichedPortfolio = {
    portfolioId,
    portfolioName: 'Test',
    userId: 'user',
    entries: [],
    notificationFrequency: NotificationFrequency.Weekly,
    proxyCompanyReplacements,
  };
  cy.intercept('GET', `**/users/portfolios/${portfolioId}/enriched-portfolio`, portfolio).as('enrichedPortfolio');
}

/**
 * Mounts the dialog with a stubbed dialog reference.
 * @returns the stub that is called when the dialog is closed
 */
function mountDialog(): Cypress.Agent<sinon.SinonStub> {
  const close = cy.stub().as('closeDialog');
  // @ts-ignore
  cy.mountWithPlugins(ProxySuggestionsDialog, {
    keycloak: minimalKeycloakMock({}),
    global: { provide: { dialogRef: { value: { data: { portfolioId }, close } } } },
  });
  return close;
}

describe('Proxy suggestions dialog', () => {
  beforeEach(() => {
    interceptCompanyValidation();
    interceptEnrichedPortfolio();
  });

  it('shows the loading screen, retries on 503 and then shows the suggestions', () => {
    let calls = 0;
    cy.intercept('POST', `**/portfolios/${portfolioId}/proxy-suggestions`, (req) => {
      calls++;
      if (calls === 1) {
        req.reply({ statusCode: 503, body: {} });
      } else {
        req.reply({ portfolioId, suggestions: createSuggestions(3) });
      }
    }).as('postSuggestions');
    mountDialog();
    cy.get('[data-test="proxy-suggestions-loading"]').should('contain.text', 'Searching for proxy suggestions');
    cy.get('[data-test="proxy-suggestions-review"]', { timeout: 10000 }).should('be.visible');
    cy.wrap(null).then(() => expect(calls).to.equal(2));
    cy.get('[data-test="proxy-suggestions-table"] tbody tr').should('have.length', 3);
    cy.get('[data-test="proxy-suggestions-table"]').should('contain.text', 'Original 01').and('contain.text', 'France');
  });

  it('closes the loading screen without sending decisions', () => {
    cy.intercept('POST', `**/portfolios/${portfolioId}/proxy-suggestions`, { statusCode: 503, body: {} });
    mountDialog();
    cy.contains('button', 'CLOSE WINDOW').click();
    cy.get('@closeDialog').should('have.been.calledOnce');
  });

  it('shows an error with a retry button for unexpected errors', () => {
    let calls = 0;
    cy.intercept('POST', `**/portfolios/${portfolioId}/proxy-suggestions`, (req) => {
      calls++;
      req.reply(calls === 1 ? { statusCode: 500, body: {} } : { portfolioId, suggestions: createSuggestions(1) });
    });
    mountDialog();
    cy.get('[data-test="proxy-suggestions-error"]').should('be.visible');
    cy.get('[data-test="proxy-suggestions-retry"]').click();
    cy.get('[data-test="proxy-suggestions-review"]').should('be.visible');
  });

  it('allows deciding per entry, clearing a decision, paging, and applying; then shows a summary', () => {
    cy.intercept('POST', `**/portfolios/${portfolioId}/proxy-suggestions`, {
      portfolioId,
      suggestions: createSuggestions(12),
    });
    cy.intercept('POST', `**/portfolios/${portfolioId}/proxy-suggestions/decisions`, {
      portfolioId,
      portfolioName: 'Test',
      userId: 'user',
      entryIds: [],
    }).as('postDecisions');
    mountDialog();

    cy.get('[data-test="proxy-suggestions-table"] tbody tr').should('have.length', 10);
    cy.get('[data-test="proxy-suggestions-apply"]').should('be.disabled');
    cy.get('[data-test="proxy-reviewed-counter"]').should('have.text', '0 of 12 reviewed');

    cy.get('[data-test="proxy-suggestions-table"] tbody tr')
      .eq(0)
      .find('[data-test="decision-ACCEPTED_REPLACE"]')
      .click();
    cy.get('[data-test="proxy-suggestions-table"] tbody tr').eq(1).find('[data-test="decision-REJECTED"]').click();
    cy.get('[data-test="proxy-suggestions-table"] tbody tr').eq(2).find('[data-test="decision-ACCEPTED_ADD"]').click();
    cy.get('[data-test="proxy-reviewed-counter"]').should('have.text', '3 of 12 reviewed');

    // clicking a selected option again clears it
    cy.get('[data-test="proxy-suggestions-table"] tbody tr').eq(2).find('[data-test="decision-ACCEPTED_ADD"]').click();
    cy.get('[data-test="proxy-reviewed-counter"]').should('have.text', '2 of 12 reviewed');

    // selection survives paging
    cy.get('.p-paginator-next').click();
    cy.get('[data-test="proxy-suggestions-table"] tbody tr').should('have.length', 2);
    cy.get('.p-paginator-prev').click();
    cy.get('[data-test="proxy-reviewed-counter"]').should('have.text', '2 of 12 reviewed');

    cy.get('[data-test="proxy-suggestions-apply"]').click();
    cy.wait('@postDecisions')
      .its('request.body')
      .should('deep.equal', [
        { proxiedCompanyId: 'proxied-01', proxyCompanyId: 'proxy-01', decision: 'ACCEPTED_REPLACE' },
        { proxiedCompanyId: 'proxied-02', proxyCompanyId: 'proxy-02', decision: 'REJECTED' },
      ]);

    cy.get('[data-test="proxy-suggestions-summary"]').should('be.visible');
    cy.get('[data-test="proxy-suggestions-summary-text"]')
      .should('contain.text', '2 decisions have been applied')
      .and('contain.text', '10 suggestions are still open');
    cy.get('[data-test="proxy-decision-tag"]').eq(0).should('have.text', 'Replaced with proxy');
    cy.get('[data-test="proxy-decision-tag"]').eq(1).should('have.text', 'Kept original');

    cy.get('[data-test="proxy-suggestions-continue"]').click();
    cy.get('[data-test="proxy-suggestions-table"] tbody tr').should('have.length', 10);
    cy.get('[data-test="proxy-reviewed-counter"]').should('have.text', '0 of 10 reviewed');
  });

  it('keeps the review open and shows an error if saving fails', () => {
    cy.intercept('POST', `**/portfolios/${portfolioId}/proxy-suggestions`, {
      portfolioId,
      suggestions: createSuggestions(2),
    });
    cy.intercept('POST', `**/portfolios/${portfolioId}/proxy-suggestions/decisions`, { statusCode: 500, body: {} });
    mountDialog();
    cy.get('[data-test="decision-REJECTED"]').first().click();
    cy.get('[data-test="proxy-suggestions-apply"]').click();
    cy.get('[data-test="proxy-suggestions-apply-error"]').should('be.visible');
    cy.get('[data-test="proxy-suggestions-review"]').should('be.visible');
  });

  it('closes via cancel without submitting decisions', () => {
    cy.intercept('POST', `**/portfolios/${portfolioId}/proxy-suggestions`, {
      portfolioId,
      suggestions: createSuggestions(2),
    });
    cy.intercept('POST', `**/proxy-suggestions/decisions`, cy.spy().as('decisionsSpy'));
    mountDialog();
    cy.get('[data-test="decision-REJECTED"]').first().click();
    cy.get('[data-test="proxy-suggestions-cancel"]').click();
    cy.get('@closeDialog').should('have.been.calledOnce');
    cy.get('@decisionsSpy').should('not.have.been.called');
  });

  it('shows the all done page with a folded overview of past decisions', () => {
    registerCompany('a', 'Alpha AG', 'DE');
    registerCompany('b', 'Beta SA', 'FR');
    interceptEnrichedPortfolio([
      { proxiedCompanyId: 'a', proxyCompanyId: 'b', decision: 'ACCEPTED_ADD' },
      { proxiedCompanyId: 'b', proxyCompanyId: 'a', decision: null },
    ]);
    cy.intercept('POST', `**/portfolios/${portfolioId}/proxy-suggestions`, { portfolioId, suggestions: [] });
    mountDialog();
    cy.get('[data-test="proxy-suggestions-all-done"]').should(
      'contain.text',
      'All current suggestions have been resolved'
    );
    cy.get('[data-test="proxy-decisions-count"]').should('contain.text', '1 decision made');
    cy.get('[data-test="proxy-decisions-table"]').should('not.exist');
    cy.get('[data-test="proxy-decisions-toggle"]').click();
    cy.get('[data-test="proxy-decisions-table"]').should('be.visible').and('contain.text', 'Alpha AG');
    cy.get('[data-test="proxy-decision-tag"]').should('have.text', 'Kept original and added proxy');
  });
});
