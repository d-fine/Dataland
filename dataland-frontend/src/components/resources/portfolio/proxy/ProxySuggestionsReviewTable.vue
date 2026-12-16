<template>
  <DataTable
    :value="rows"
    dataKey="key"
    removableSort
    paginator
    :rows="10"
    :rowsPerPageOptions="[5, 10, 20, 50]"
    paginatorTemplate="FirstPageLink PrevPageLink PageLinks NextPageLink LastPageLink RowsPerPageDropdown"
    data-test="proxy-suggestions-table"
  >
    <Column field="companyName" header="Company Name" sortable style="min-width: 14rem">
      <template #body="{ data }">
        <ProxyCompanyLink :company-id="data.proxiedCompanyId" :name="data.companyName" />
      </template>
    </Column>
    <Column field="country" header="Country" sortable style="min-width: 8rem" />
    <Column field="proxyName" header="Proxy Name" sortable style="min-width: 14rem">
      <template #body="{ data }">
        <ProxyCompanyLink :company-id="data.proxyCompanyId" :name="data.proxyName" />
      </template>
    </Column>
    <Column field="proxyCountry" header="Proxy Country" sortable style="min-width: 8rem" />
    <Column v-for="option in decisionOptions" :key="option.value" style="min-width: 9rem; text-align: center">
      <template #header>
        <span class="decision-header">
          {{ option.header }}
          <i v-tooltip.top="option.tooltip" class="pi pi-info-circle" :aria-label="option.tooltip" />
        </span>
      </template>
      <template #body="{ data }">
        <RadioButton
          :modelValue="selections[data.key]"
          :value="option.value"
          :name="`decision-${data.key}`"
          :aria-label="`${option.header}: ${data.companyName}`"
          :data-test="`decision-${option.value}`"
          @click="emit('select', data, option.value)"
        />
      </template>
    </Column>
    <template #paginatorend>
      <span data-test="proxy-reviewed-counter">{{ numberOfReviewed }} of {{ rows.length }} reviewed</span>
    </template>
  </DataTable>
</template>

<script setup lang="ts">
import Column from 'primevue/column';
import DataTable from 'primevue/datatable';
import RadioButton from 'primevue/radiobutton';
import Tooltip from 'primevue/tooltip';
import { ProxyCompanyReplacementDecisionEnum } from '@clients/userservice';
import ProxyCompanyLink from '@/components/resources/portfolio/proxy/ProxyCompanyLink.vue';
import type { ProxyDecisionRow } from '@/components/resources/portfolio/proxy/ProxySuggestionTypes.ts';

defineProps<{
  rows: ProxyDecisionRow[];
  selections: Record<string, ProxyCompanyReplacementDecisionEnum>;
  numberOfReviewed: number;
}>();
const emit = defineEmits<{
  select: [row: ProxyDecisionRow, decision: ProxyCompanyReplacementDecisionEnum];
}>();

const vTooltip = Tooltip;

const decisionOptions = [
  {
    value: ProxyCompanyReplacementDecisionEnum.AcceptedReplace,
    header: 'Replace with Proxy',
    tooltip: 'The original company is replaced by the proxy company in the portfolio.',
  },
  {
    value: ProxyCompanyReplacementDecisionEnum.Rejected,
    header: 'Keep Original',
    tooltip: 'The portfolio stays unchanged. The proxy is not added.',
  },
  {
    value: ProxyCompanyReplacementDecisionEnum.AcceptedAdd,
    header: 'Keep Original and Add Proxy',
    tooltip: 'The original company stays in the portfolio and the proxy company is added.',
  },
];
</script>

<style scoped>
.decision-header {
  display: inline-flex;
  align-items: center;
  gap: 0.5rem;
  font-weight: 600;
}
</style>
