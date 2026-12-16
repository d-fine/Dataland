import { describeIf } from '@e2e/support/TestUtility';
import { IdentifierType } from '@clients/backend';
import { getAdminToken } from '@e2e/utils/Auth';
import { generateDummyCompanyInformation, getOrUploadCompanyViaApi } from '@e2e/utils/CompanyUpload';
import { assertDefined } from '@/utils/TypeScriptUtils';

const mediumTimeoutInMs = Number(Cypress.expose('medium_timeout_in_ms') ?? 30000);

/**
 * Enters a company identifier in the open portfolio dialog, adds it and waits until it is listed.
 * Must be called within the dialog context. Verifies each step so that a lost input fails visibly.
 * @param companyId - The company identifier to add.
 * @param expectedCompanyCount - The number of companies expected in the portfolio after adding.
 */
function addCompanyToOpenDialog(companyId: string, expectedCompanyCount: number): void {
  cy.get('[data-test="company-identifiers-input"]:visible').should('not.be.disabled').clear();
  cy.get('[data-test="company-identifiers-input"]:visible').type(companyId);
  cy.get('[data-test="company-identifiers-input"]:visible').should('have.value', companyId);
  cy.get('[data-test="invalidIdentifierErrorMessage"]:visible').should('not.exist');
  cy.get('[data-test="portfolio-dialog-add-companies"]:visible').click();
  cy.wait('@companyValidation').its('response.statusCode').should('equal', 200);
  cy.get('#existing-company-identifiers li').should('have.length', expectedCompanyCount);
  cy.get('[data-test="company-identifiers-input"]:visible').should('have.value', '');
  cy.get('[data-test="invalidIdentifierErrorMessage"]').should('not.exist');
}

/**
 * Waits until the open portfolio dialog has finished its opening transition.
 * After the transition PrimeVue moves the focus to the close button of the dialog. Typing before that moment
 * loses the input because the focus is taken away while typing.
 */
function waitForPortfolioDialogToBeReady(): void {
  cy.focused().should('have.class', 'p-dialog-close-button');
}

/**
 * Adds a portfolio via the UI.
 * @param name - The name of the portfolio to add.
 * @param companyId - The company identifier to add.
 */
function addPortfolio(name: string, companyId: string): void {
  cy.get('button[data-test="add-portfolio"]').click({
    timeout: mediumTimeoutInMs,
  });
  cy.get('.p-dialog').should('have.length', 1);
  waitForPortfolioDialogToBeReady();
  cy.get('.p-dialog').within(() => {
    cy.get('.p-dialog-header').contains('Add Portfolio');
    cy.get('.portfolio-dialog-content').should('exist');
    cy.get('[data-test="portfolio-name-input"]:visible').type(name);
    cy.get('[data-test="portfolio-dialog-save-button"]').should('be.disabled');
    cy.get('[data-test="invalidIdentifierErrorMessage"]').should('not.exist');
    addCompanyToOpenDialog(companyId, 1);
    cy.get('[data-test="portfolio-dialog-save-button"]').should('not.be.disabled');
    cy.get('[data-test="portfolio-dialog-save-button"]').click({
      timeout: mediumTimeoutInMs,
    });
  });
  cy.wait(['@getEnrichedPortfolio', '@getPortfolioNames']);
  closeProxySuggestionsDialogOpenedAfterCreation();
  cy.get(`[data-test="${name}"]`).should('exist');
}

/**
 * Waits for the proxy suggestion flow that starts automatically after a portfolio has been created and closes it.
 * The LLM-based search is mocked (see the intercept in beforeEach), so the dialog directly shows the "all done" page.
 */
function closeProxySuggestionsDialogOpenedAfterCreation(): void {
  cy.wait('@postProxySuggestions');
  cy.get('[data-test="proxy-suggestions-all-done"]').should('be.visible');
  cy.get('[data-test="proxy-suggestions-close"]').click();
  cy.get('.p-dialog').should('not.exist');
}

/**
 * Deletes a portfolio via the UI.
 * @param name - The name of the portfolio to delete.
 */
function deletePortfolio(name: string): void {
  cy.get(`[data-test="${name}"]`).should('exist').click();
  cy.get(`[data-test="portfolio-${name}"] [data-test="edit-portfolio"]`).click({
    timeout: mediumTimeoutInMs,
  });
  cy.get('[data-test="portfolio-dialog-delete-button"]').click({
    timeout: mediumTimeoutInMs,
  });
  cy.get(`[data-test="${name}"]`).should('not.exist');
}

/**
 * Activates active monitoring for a portfolio.
 * @param portfolioToActivate - The name of the portfolio to delete.
 */
function activateActiveMonitoringForPortfolio(portfolioToActivate: string): void {
  cy.get(`[data-test="${portfolioToActivate}"]`).click();
  cy.get(`[data-test="portfolio-${portfolioToActivate}"] [data-test="monitor-portfolio"]`).click({
    timeout: mediumTimeoutInMs,
  });

  cy.get('.p-dialog').find('.p-dialog-header').contains(`Monitoring of`);

  cy.get('.p-dialog')
    .find('.portfolio-monitoring-content')
    .within(() => {
      cy.get('[data-test="activateMonitoringToggle"]').click();
    });

  cy.get('.p-dialog')
    .find('.portfolio-monitoring-content')
    .within(() => {
      cy.get('[data-test="frameworkSelection"]')
        .contains('EU Taxonomy')
        .parent()
        .find('input[type="checkbox"]')
        .click();
      cy.get('[data-test="timeWindowThresholdToggle"]').click();
      cy.get('[data-test="saveChangesButton"]').click({
        timeout: mediumTimeoutInMs,
      });
    });
  cy.wait('@patchMonitoring')
    .its('request.body')
    .should((body) => {
      expect(body.isMonitored).to.be.true;
      expect(body.monitoredFrameworks).to.include('eutaxonomy');
      expect(body.timeWindowThreshold).to.equal('Extended');
    });

  cy.get('[data-test="success-modal"]').should('exist');
  cy.get('[data-test="close-success-modal-button"]').should('exist').click();
}

describeIf(
  'As a user I want to be able to create, edit, delete, and monitor my portfolios',
  {
    executionEnvironments: ['developmentLocal', 'ci', 'developmentCd'],
  },
  () => {
    let permIdOfExistingCompany: string;
    let permIdOfSecondCompany: string;
    const companyTimestamp = Date.now();
    let portfolioTimestamp: number;
    let portfolioName: string;
    let secondPortfolioTimestamp: number;
    let secondPortfolioName: string;
    let editedSecondPortfolioName: string;

    before(() => {
      getAdminToken().then(async (token) => {
        const companyToUpload = generateDummyCompanyInformation(`Test Co. ${companyTimestamp}`);
        permIdOfExistingCompany = assertDefined(companyToUpload.identifiers[IdentifierType.PermId][0]);
        await getOrUploadCompanyViaApi(token, companyToUpload);
        const secondCompanyToUpload = generateDummyCompanyInformation(`Test Co.2 ${companyTimestamp}`);
        permIdOfSecondCompany = assertDefined(secondCompanyToUpload.identifiers[IdentifierType.PermId][0]);
        await getOrUploadCompanyViaApi(token, secondCompanyToUpload);
      });
    });

    beforeEach(() => {
      portfolioTimestamp = Date.now();
      portfolioName = `E2E-Test-Portfolio-${portfolioTimestamp}`;
      secondPortfolioTimestamp = portfolioTimestamp + 1;
      secondPortfolioName = `E2E-Test-Portfolio-Second-${secondPortfolioTimestamp}`;
      editedSecondPortfolioName = `${secondPortfolioName}-Edited`;

      cy.ensureLoggedInAsAdmin();
      cy.visitAndCheckAppMount('/portfolios');
      cy.intercept('PATCH', '**/users/portfolios/**/monitoring').as('patchMonitoring');
      cy.intercept('GET', '**/users/portfolios/names').as('getPortfolioNames');
      cy.intercept('GET', '**/users/portfolios/**/enriched-portfolio').as('getEnrichedPortfolio');
      cy.intercept('POST', '**/api/companies/validation').as('companyValidation');
      cy.intercept('PUT', '**/portfolios/**').as('replacePortfolio');
      cy.intercept('POST', '**/portfolios/*/proxy-suggestions', (req) => {
        const portfolioId = req.url.split('/portfolios/')[1]?.split('/')[0];
        req.reply({ statusCode: 200, body: { portfolioId, suggestions: [] } });
      }).as('postProxySuggestions');
      cy.window().then((win) => {
        cy.stub(win, 'confirm').returns(true);
      });
    });

    it('Creates, edits, deletes and monitors two portfolios, verifying correct display and deletion', () => {
      // Create two portfolios and verify correct display
      addPortfolio(portfolioName, permIdOfExistingCompany);
      addPortfolio(secondPortfolioName, permIdOfExistingCompany);
      cy.get(`[data-test="portfolio-${secondPortfolioName}"]`).should('be.visible');
      cy.get(`[data-test="portfolio-${portfolioName}"]`).should('not.be.visible');
      cy.get(`[data-test="portfolio-${secondPortfolioName}"] .p-datatable-tbody tr`).should('have.length', 1);

      // Edit the second portfolio and verify it is displayed afterward
      cy.get(`[data-test="${secondPortfolioName}"]`).click();
      cy.get(`[data-test="portfolio-${secondPortfolioName}"] [data-test="edit-portfolio"]`).click({
        timeout: mediumTimeoutInMs,
      });
      cy.get('.p-dialog').within(() => {
        cy.get('.p-dialog-header').contains('Edit Portfolio');
        waitForPortfolioDialogToBeReady();
        cy.get('.portfolio-dialog-content').within(() => {
          cy.get('[data-test="portfolio-name-input"]:visible').click();
          cy.get('[data-test="portfolio-name-input"]:visible').type('{selectAll}{backspace}');
          cy.get('[data-test="portfolio-name-input"]:visible').should('have.value', '');
          cy.get('[data-test="portfolio-name-input"]:visible').type(editedSecondPortfolioName);
          cy.get('[data-test="portfolio-name-input"]:visible').should('have.value', editedSecondPortfolioName);
          addCompanyToOpenDialog(permIdOfSecondCompany, 2);
          cy.get('[data-test="portfolio-dialog-save-button"]').click({
            timeout: mediumTimeoutInMs,
          });
        });
      });
      cy.wait('@replacePortfolio')
        .its('request.body')
        .should((body) => {
          expect(body.portfolioName).to.equal(editedSecondPortfolioName);
        });
      cy.wait('@getEnrichedPortfolio');
      cy.wait('@getPortfolioNames', { timeout: mediumTimeoutInMs });
      cy.get(`[data-test="portfolio-${portfolioName}"]`).should('not.be.visible');
      cy.contains('[data-test="portfolios"] .tabview-header', editedSecondPortfolioName, {
        timeout: mediumTimeoutInMs,
      })
        .should('be.visible')
        .click();
      cy.get(`[data-test="portfolio-${editedSecondPortfolioName}"]`).should('be.visible');
      cy.get(`[data-test="portfolio-${editedSecondPortfolioName}"] .p-datatable-tbody tr`).should('have.length', 2);

      activateActiveMonitoringForPortfolio(editedSecondPortfolioName);

      // Go to a company in the second portfolio, return, and verify the second portfolio tab is displayed
      cy.get(`[data-test="portfolio-${editedSecondPortfolioName}"]`).should('be.visible');
      cy.get(`[data-test="view-company-button"]:visible`).first().find('.p-button-label').click();
      cy.url().should('include', '/companies/');
      cy.visit('/portfolios');
      cy.wait(['@getEnrichedPortfolio', '@getPortfolioNames']);
      cy.get(`[data-test="portfolio-${editedSecondPortfolioName}"]`).should('be.visible');
      cy.get(`[data-test="portfolio-${portfolioName}"]`).should('not.be.visible');

      deletePortfolio(editedSecondPortfolioName);
      deletePortfolio(portfolioName);
    });
  }
);
