import { type useDialog } from 'primevue/usedialog';
import ProxySuggestionsDialog from '@/components/resources/portfolio/proxy/ProxySuggestionsDialog.vue';

const DIALOG_HEADER = 'Proxy Suggestions';

/**
 * Opens the proxy suggestions dialog for a portfolio.
 * @param dialog the dialog service obtained via useDialog()
 * @param portfolioId the id of the portfolio to review proxy suggestions for
 * @param onClose called once the dialog has been closed
 */
export function openProxySuggestionsDialog(
  dialog: ReturnType<typeof useDialog>,
  portfolioId: string,
  onClose?: () => void
): void {
  dialog.open(ProxySuggestionsDialog, {
    props: {
      header: DIALOG_HEADER,
      modal: true,
      style: { width: '90vw', maxWidth: '1300px' },
    },
    data: { portfolioId },
    onClose: () => onClose?.(),
  });
}
