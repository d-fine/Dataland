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
 * specs that are listed explicitly in the respective branch below. A new spec is therefore NOT run in any CD
 * unless it is added there manually. (describeIf still decides per suite whether it runs in the environment.)
 */

const executionEnvironment = Cypress.expose('EXECUTION_ENVIRONMENT');
const isDevelopmentCd = executionEnvironment === 'developmentCd';
const isPreviewCd = executionEnvironment === 'previewCd';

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
  } else if (isDevelopmentCd) {
    require('./landing-page');
    require('./swagger-ui');
    require('./user-api-key');
    require('./framework-view-and-upload-journey/UploadFrameworkDataJourney');
    require('./framework-view-and-upload-journey/EditDataPointDialog');
    require('./framework-view-and-upload-journey/FrameworkViewPage');
    require('./company-cockpit/UsersPage');
    require('./company-cockpit/Navigation');
    require('./company-cockpit/UploadDocument');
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
  } else if (isDevelopmentCd) {
    require('./eu-taxonomy-financials/FileUploadAndLinking');
    require('./eutaxonomy-financials-2026-73');
    require('./eu-taxonomy-non-financials/DataUpload');
    require('./eutaxonomy-non-financials-2026-73');
    require('./company-ownership/CompanyOwnershipUserJourney');
    require('./user-experience/HeaderTabs');
    require('./portfolios/MyPortfolios');
    require('./portfolios/SharePortfolio');
    require('./data-sourcing/SingleDataRequest');
    require('./data-sourcing/ViewDataRequestPage');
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
  if (isDevelopmentCd) {
    require('./search-company-framework-data/SearchCompaniesForFrameworkData');
    require('./search-company-framework-data/SearchCompaniesForFrameworkDataDropdownFilter');
  } else if (!isPreviewCd) {
    require('./search-company-framework-data');
  }
}

if (testGroupingDisabled || cypressTestGroup === 5) {
  if (isDevelopmentCd) {
    require('./data-download/CompanyReportDownload');
    require('./data-download/DownloadMyPortfolios');
    require('./data-download/DataDownload');
  } else if (!isPreviewCd) {
    require('./data-download');
  }
}

if (testGroupingDisabled || cypressTestGroup === 6) {
  if (isDevelopmentCd) {
    require('./quality-assurance/CheckQaProcedure');
    require('./judgement/CheckJudgementProcedure');
  } else if (!isPreviewCd) {
    require('./quality-assurance');
    require('./judgement');
  }
}
