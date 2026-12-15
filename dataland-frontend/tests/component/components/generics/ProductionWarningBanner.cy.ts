import ProductionWarningBanner from '@/components/generics/ProductionWarningBanner.vue';
import { isProductionEnvironment } from '@/utils/EnvironmentUtils';
import { minimalKeycloakMock } from '@ct/testUtils/Keycloak';
import { getMountingFunction } from '@ct/testUtils/Mount';
import {
  KEYCLOAK_ROLE_ADMIN,
  KEYCLOAK_ROLE_JUDGE,
  KEYCLOAK_ROLE_REVIEWER,
  KEYCLOAK_ROLE_UPLOADER,
  KEYCLOAK_ROLE_USER,
} from '@/utils/KeycloakRoles';

describe('Component tests for the production warning banner', () => {
  const productionHostname = 'dataland.com';
  const bannerSelector = '[data-test="production-warning-banner"]';

  /**
   * Mounts the banner for a user with the given roles on the given hostname
   * @param roles the keycloak roles of the logged-in user
   * @param hostname the hostname the banner believes it is running on
   */
  function mountBanner(roles: string[], hostname: string): void {
    getMountingFunction({ keycloak: minimalKeycloakMock({ roles }) })(
      //@ts-ignore
      ProductionWarningBanner,
      { props: { hostname } }
    );
  }

  it('Recognizes only dataland.com as production environment', () => {
    expect(isProductionEnvironment('dataland.com')).to.equal(true);
    expect(isProductionEnvironment('test.dataland.com')).to.equal(false);
    expect(isProductionEnvironment('local-dev.dataland.com')).to.equal(false);
    expect(isProductionEnvironment('localhost')).to.equal(false);
  });

  [KEYCLOAK_ROLE_ADMIN, KEYCLOAK_ROLE_REVIEWER, KEYCLOAK_ROLE_JUDGE, KEYCLOAK_ROLE_UPLOADER].forEach((role) => {
    it(`Shows the banner on production for a user with role ${role}`, () => {
      mountBanner([KEYCLOAK_ROLE_USER, role], productionHostname);
      cy.get(bannerSelector).should('be.visible').and('contain.text', 'production');
    });
  });

  it('Does not show the banner on production for a normal user', () => {
    mountBanner([KEYCLOAK_ROLE_USER], productionHostname);
    cy.get(bannerSelector).should('not.exist');
  });

  it('Does not show the banner on non-production environments, even for admins', () => {
    mountBanner([KEYCLOAK_ROLE_USER, KEYCLOAK_ROLE_ADMIN], 'test.dataland.com');
    cy.get(bannerSelector).should('not.exist');
  });
});
