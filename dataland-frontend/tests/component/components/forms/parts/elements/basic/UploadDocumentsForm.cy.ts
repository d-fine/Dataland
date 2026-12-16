import UploadDocumentsForm from '@/components/forms/parts/elements/basic/UploadDocumentsForm.vue';
import { UploadDocuments } from '@sharedUtils/components/UploadDocuments';

describe('Component tests for the UploadDocumentsForm', () => {
  it('Check that error messages are displayed only under the right circumstances', () => {
    const uploadDocuments = new UploadDocuments();
    const maximumAcceptedFileSize = 100 * 1024 * 1024;
    //@ts-ignore
    cy.mountWithPlugins(UploadDocumentsForm, {
      data() {
        return {
          name: 'UploadReports',
        };
      },
    });
    cy.get("div[data-test='upload-documents-UploadReports']").should('exist');
    uploadDocuments.errorMessage().should('not.exist');
    uploadDocuments.selectDummyFile('justRight', maximumAcceptedFileSize);
    uploadDocuments.errorMessage().should('not.exist');
    uploadDocuments.selectDummyFile('tooLarge', maximumAcceptedFileSize + 1);
    uploadDocuments
      .errorMessage()
      .should('not.have.css', 'display', 'none')
      .should('contain.text', 'tooLarge.pdf: Invalid file size, file size should be smaller than 100 MB.');
    uploadDocuments.dismissErrorMessage();
    uploadDocuments.errorMessage().should('not.exist');
  });
});
