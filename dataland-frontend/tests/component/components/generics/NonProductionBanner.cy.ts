import { isProductionEnvironment } from '@/utils/EnvironmentUtils';
import NonProductionBanner from '@/components/generics/NonProductionBanner.vue';

describe('Component tests for the non production banner', () => {
  it('Recognizes only dataland.com as production environment', () => {
    expect(isProductionEnvironment('dataland.com')).to.equal(true);
    expect(isProductionEnvironment('test.dataland.com')).to.equal(false);
    expect(isProductionEnvironment('local-dev.dataland.com')).to.equal(false);
    expect(isProductionEnvironment('localhost')).to.equal(false);
  });

  it('Shows the banner when not running on the production domain', () => {
    //@ts-ignore
    cy.mountWithPlugins(NonProductionBanner, {});
    cy.get('[data-test="non-production-banner"]').should('be.visible').and('contain.text', 'not');
  });
});
