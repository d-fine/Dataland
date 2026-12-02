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
 * The development and preview CD do not use groups 1 - 6. They use dedicated groups that are run one after another:
 * 201 - Smoke tests: fast, no prepopulated data needed. A failure should stop the pipeline early.
 * 202 - Read-only user journeys: need prepopulated data. Currently only run in the development CD.
 * Specs are listed individually, so new specs are not run in a CD unless they are added here.
 */
const cdSmokeGroup = 201;
const cdJourneyGroup = 202;

/**
 * Smoke specs run by every CD. They verify that the deployment works (services reachable, login, headers, admin
 * console protection). Functional behaviour is already covered by the CI and is not repeated here.
 */
function requireBaselineSmokeSpecs(): void {
  require('./infrastructure');
  require('./user-authentication/Login');
  require('./user-authentication/VisitPagesUnauth');
  require('./user-authentication/VerifyPkceFlow');
  require('./landing-page/Website');
  require('./swagger-ui/Swagger');
  // Needs the admin tunnel (see CypressCdTests.yaml).
  require('./admin-tools/AdminConsoleSecurity');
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
 * Read-only journey specs of the development CD. They need prepopulated data. Add development-only specs here.
 */
function requireDevelopmentCdJourneySpecs(): void {
  require('./search-company-framework-data/SearchCompaniesForFrameworkData');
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

  if (isDevelopmentCd && (testGroupingDisabled || cypressTestGroup === cdJourneyGroup)) {
    if (runPrepopulation) {
      require('./prepopulation');
      // Fails with a clear message if the prepopulation did not complete.
      require('./prepopulation/AwaitPrepopulation');
    }
    requireDevelopmentCdJourneySpecs();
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
