const testGroupingDisabled = Cypress.expose('TEST_GROUP') == null || Number.isNaN(Number(Cypress.expose('TEST_GROUP')));

let cypressTestGroup: number | undefined;
if (!testGroupingDisabled) {
  cypressTestGroup = Number.parseInt(String(Cypress.expose('TEST_GROUP')));
}

const singlePopulate = !testGroupingDisabled && Cypress.expose('SINGLE_POPULATE') === true;
const runPrepopulation = Cypress.expose('RUN_PREPOPULATION') !== false;

if (testGroupingDisabled) {
  console.log('Test grouping disabled. Loading all tests...');
} else {
  console.log(`Test grouping enabled. Loading tests for group ${String(cypressTestGroup)}`);
}

/**
 * Test grouping overview
 * 1 - 6      : Traditional E2E-Tests
 * 101 - 102  : Restartability E2E-Tests
 *
 * Local and CI runs load every spec of a group. CD runs are opt-in: developmentCd and previewCd only load the
 * specs that are listed explicitly in their respective branches below. A new spec is therefore NOT run in any CD
 * unless it is added there manually. (describeIf still decides per suite whether it runs in the environment.)
 */

const executionEnvironment = Cypress.expose('EXECUTION_ENVIRONMENT');
const isDevelopmentCd = executionEnvironment === 'developmentCd';
const isPreviewCd = executionEnvironment === 'previewCd';

/**
 * The development and preview CD do not use groups 1 - 6. They use dedicated groups:
 * 201 - Smoke tests: fast, no prepopulated data needed, and everything that needs the admin tunnel.
 * 202 - Read-only user journeys: slower specs that exercise user flows. Run in the development and preview CD.
 *       Only the development CD prepopulates data.
 * The groups are run in parallel (see CD.yaml), so they must not depend on each other.
 * Specs are listed individually, so new specs are not run in a CD unless they are added here.
 */
const cdSmokeGroup = 201;
const cdJourneyGroup = 202;

/**
 * Smoke specs run by every CD. They verify that the deployment works (services reachable, login, registration,
 * headers, admin tools). Specs that need the admin tunnel (see CypressCdTests.yaml) must live in this group.
 */
function requireBaselineSmokeSpecs(): void {
  require('./infrastructure');
  require('./user-authentication/Login');
  // Verifies the newly registered user via the admin console, so it needs the admin tunnel.
  require('./user-authentication/Register');
  require('./user-authentication/VisitPagesUnauth');
  require('./user-authentication/VerifyPkceFlow');
  require('./user-authentication/VerifyEmailLogoExists');
  require('./user-authentication/SessionTimeout');
  require('./landing-page/Website');
  require('./swagger-ui/Swagger');
  require('./admin-tools/AdminConsoleSecurity');
  require('./admin-tools/PGAdmin');
  // Checks that all RabbitMQ queues exist, i.e. that the services are connected to the message broker.
  require('./admin-tools/RabbitMQAdmin');
}

/**
 * Smoke specs that only the development CD runs in addition to the baseline. Add development-only specs here.
 */
function requireDevelopmentCdSpecificSmokeSpecs(): void {}

/**
 * Smoke specs that only the preview CD runs in addition to the baseline. Add preview-only specs here.
 */
function requirePreviewCdSpecificSmokeSpecs(): void {}

/**
 * Read-only journey specs run by every CD. They do not need prepopulated data (their describeIf blocks skip what does).
 */
function requireBaselineJourneySpecs(): void {
  // Only the spec that talks to the api-key-manager. The other specs of user-api-key only test the frontend with
  // mocked responses or menu navigation, which the CI already covers.
  require('./user-api-key/GenerateApiKey');
  require('./user-authentication/LandingPageRedirect');
  require('./search-company-framework-data/SearchCompaniesForFrameworkDataDropdownFilter');
}

/**
 * Journey specs that only the development CD runs. They need prepopulated data.
 */
function requireDevelopmentCdJourneySpecs(): void {
  require('./search-company-framework-data/SearchCompaniesForFrameworkData');
}

/**
 * Journey specs that only the preview CD runs. They must not rely on prepopulated data.
 */
function requirePreviewCdJourneySpecs(): void {
  // Does one real proxy search against Azure OpenAI to verify that the company service is connected to it.
  require('./proxy-finder');
}

if (isDevelopmentCd || isPreviewCd) {
  if (testGroupingDisabled || cypressTestGroup === cdSmokeGroup) {
    requireBaselineSmokeSpecs();
    if (isDevelopmentCd) {
      requireDevelopmentCdSpecificSmokeSpecs();
    } else {
      requirePreviewCdSpecificSmokeSpecs();
    }
  }

  if (testGroupingDisabled || cypressTestGroup === cdJourneyGroup) {
    if (isDevelopmentCd && runPrepopulation) {
      require('./prepopulation');
      // Fails with a clear message if the prepopulation did not complete.
      require('./prepopulation/AwaitPrepopulation');
    }
    requireBaselineJourneySpecs();
    if (isDevelopmentCd) {
      requireDevelopmentCdJourneySpecs();
    } else {
      requirePreviewCdJourneySpecs();
    }
  }
} else {
  require('./infrastructure');

  if (runPrepopulation) {
    if (!singlePopulate || cypressTestGroup === 1 || cypressTestGroup === 101) {
      require('./prepopulation');
    } else {
      require('./prepopulation/AwaitPrepopulation');
    }
  }

  if (testGroupingDisabled || cypressTestGroup === 1) {
    require('./landing-page');
    require('./swagger-ui');
    require('./user-api-key');
    require('./framework-view-and-upload-journey');
    require('./company-cockpit');
  }

  if (testGroupingDisabled || cypressTestGroup === 2) {
    require('./eu-taxonomy-financials');
    require('./eutaxonomy-financials-2026-73');
    require('./eu-taxonomy-non-financials');
    require('./eutaxonomy-non-financials-2026-73');
    require('./company-ownership');
    require('./user-experience');
    require('./portfolios');
    require('./data-sourcing');
  }

  if (testGroupingDisabled || cypressTestGroup === 3) {
    /**
     * user-authentication and admin-tools both need the admin tunnel to be present.
     * That's why they live together.
     */

    require('./user-authentication');
    require('./admin-tools');
  }

  if (testGroupingDisabled || cypressTestGroup === 4) {
    require('./search-company-framework-data');
  }

  if (testGroupingDisabled || cypressTestGroup === 5) {
    require('./data-download');
  }

  if (testGroupingDisabled || cypressTestGroup === 6) {
    require('./quality-assurance');
    require('./judgement');
  }
}
