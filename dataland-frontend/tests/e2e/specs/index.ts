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
 * 201        : CD smoke tests
 * 202        : CD user journey tests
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
 * 202 - User journeys: slower specs that exercise user flows.
 * The preview CD only runs read-only specs, which must never write or delete data. The development CD may also run
 * specs that write or delete data (e.g. register users, create or revoke API keys, change portfolios, upload
 * companies or datasets). Only the development CD prepopulates data.
 * The groups are run in parallel (see CD.yaml), so they must not depend on each other.
 * Specs are listed individually, so new specs are not run in a CD unless they are added here.
 */

/**
 * Read-only smoke specs run by every CD (development and preview). They verify that the deployment works (services
 * reachable, login, headers, admin tools) and must neither write nor delete data. Specs that need the admin tunnel (see
 * CypressCdTests.yaml) must live in this group.
 */
function requireBaselineSmokeSpecs(): void {
  require('./infrastructure');
  require('./user-authentication/Login');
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
 * Read-only journey specs run by every CD (development and preview). They must neither write nor delete data. They do not need
 * prepopulated data (their describeIf blocks skip what does).
 */
function requireBaselineJourneySpecs(): void {
  require('./search-company-framework-data/SearchCompaniesForFrameworkDataDropdownFilter');
}

/**
 * Smoke specs that write or delete data. They are only run by the development CD, never by the preview CD.
 */
function requireDevelopmentCdSmokeSpecs(): void {
  // Registers a new user on every run and verifies it via the admin console, so it needs the admin tunnel.
  require('./user-authentication/Register');
}

/**
 * Journey specs that write or delete data. They are only run by the development CD, never by the preview CD. Some of
 * them also need prepopulated data.
 */
function requireDevelopmentCdJourneySpecs(): void {
  // Only the spec that talks to the api-key-manager. The other specs of user-api-key only test the frontend with
  // mocked responses or menu navigation, which the CI already covers. Creates an API key for the reader.
  require('./user-api-key/GenerateApiKey');
  // Revokes the API key that GenerateApiKey created, so that the reader has no API key after the run.
  require('./user-api-key/RevokeApiKey');
  // Deletes and creates portfolios of the admin.
  require('./user-authentication/LandingPageRedirect');
  require('./search-company-framework-data/SearchCompaniesForFrameworkData');
}

if (isDevelopmentCd || isPreviewCd) {
  if (testGroupingDisabled || cypressTestGroup === 201) {
    requireBaselineSmokeSpecs();
    if (isDevelopmentCd) {
      requireDevelopmentCdSmokeSpecs();
    }
  }

  if (testGroupingDisabled || cypressTestGroup === 202) {
    if (isDevelopmentCd && runPrepopulation) {
      require('./prepopulation');
      // Fails with a clear message if the prepopulation did not complete.
      require('./prepopulation/AwaitPrepopulation');
    }
    requireBaselineJourneySpecs();
    if (isDevelopmentCd) {
      requireDevelopmentCdJourneySpecs();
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
