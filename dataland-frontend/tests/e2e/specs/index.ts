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
 * The development CD does not use groups 1 - 6. It uses two dedicated groups that are run one after another:
 * 201 - Smoke tests: fast, no prepopulated data needed. A failure should stop the pipeline early.
 * 202 - Critical user journeys: need prepopulated data.
 * Specs are listed individually, so new specs are not run in the development CD unless they are added here.
 */
const developmentCdSmokeGroup = 201;
const developmentCdJourneyGroup = 202;

if (isDevelopmentCd) {
  if (testGroupingDisabled || cypressTestGroup === developmentCdSmokeGroup) {
    require('./infrastructure');

    describe('User Authentication Tests', () => {
      require('./user-authentication/Login');
      require('./user-authentication/VisitPagesUnauth');
      require('./user-authentication/VerifyPkceFlow');
    });
    describe('Website Tests', () => {
      require('./landing-page/Website');
    });
    describe('Swagger UI tests', () => {
      require('./swagger-ui/Swagger');
    });
    describe('User api key tests', () => {
      require('./user-api-key/DropDownMenuApiKeyElement');
      require('./user-api-key/GenerateApiKey');
    });
    /**
     * Needs the admin tunnel (see CypressCdTests.yaml), because the file also contains the test that checks
     * that the admin console is reachable via dataland-admin.
     */
    require('./admin-tools/AdminConsoleSecurity');
  }

  if (testGroupingDisabled || cypressTestGroup === developmentCdJourneyGroup) {
    if (runPrepopulation) {
      if (!singlePopulate || cypressTestGroup === developmentCdJourneyGroup) {
        require('./prepopulation');
      } else {
        require('./prepopulation/AwaitPrepopulation');
      }
    }

    require('./framework-view-and-upload-journey/UploadFrameworkDataJourney');
    require('./eutaxonomy-financials-2026-73/DataIntegrity');
    require('./eutaxonomy-non-financials-2026-73/DataIntegrity');
    require('./search-company-framework-data/SearchCompaniesForFrameworkData');
    require('./data-download/DataDownload');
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
    if (isPreviewCd) {
      require('./landing-page');
      require('./swagger-ui');
      require('./user-api-key');
    } else {
      require('./landing-page');
      require('./swagger-ui');
      require('./user-api-key');
      require('./framework-view-and-upload-journey');
      require('./company-cockpit');
    }
  }

  if (testGroupingDisabled || cypressTestGroup === 2) {
    if (isPreviewCd) {
      require('./eutaxonomy-financials-2026-73');
      require('./eutaxonomy-non-financials-2026-73');
    } else {
      require('./eu-taxonomy-financials');
      require('./eutaxonomy-financials-2026-73');
      require('./eu-taxonomy-non-financials');
      require('./eutaxonomy-non-financials-2026-73');
      require('./company-ownership');
      require('./user-experience');
      require('./portfolios');
      require('./data-sourcing');
    }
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
    if (!isPreviewCd) {
      require('./search-company-framework-data');
    }
  }

  if (testGroupingDisabled || cypressTestGroup === 5) {
    if (!isPreviewCd) {
      require('./data-download');
    }
  }

  if (testGroupingDisabled || cypressTestGroup === 6) {
    if (!isPreviewCd) {
      require('./quality-assurance');
      require('./judgement');
    }
  }
}
