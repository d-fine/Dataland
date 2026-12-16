<template>
  <DataTable
    :value="tableRows"
    dataKey="key"
    removableSort
    paginator
    :rows="5"
    :rowsPerPageOptions="[5, 10, 20, 50]"
    paginatorTemplate="FirstPageLink PrevPageLink PageLinks NextPageLink LastPageLink RowsPerPageDropdown"
    data-test="proxy-decisions-table"
  >
    <Column field="companyName" header="Original company" sortable style="min-width: 14rem">
      <template #body="{ data }">
        <div>{{ data.companyName }}</div>
        <div class="decision-country">{{ data.country }}</div>
      </template>
    </Column>
    <Column field="proxyName" header="Suggested proxy" sortable style="min-width: 14rem">
      <template #body="{ data }">
        <div>{{ data.proxyName }}</div>
        <div class="decision-country">{{ data.proxyCountry }}</div>
      </template>
    </Column>
    <Column field="decisionLabel" header="Decision" sortable style="min-width: 12rem">
      <template #body="{ data }">
        <Tag
          :value="data.decisionLabel"
          :severity="data.severity"
          data-test="proxy-decision-tag"
          class="decision-tag"
        />
      </template>
    </Column>
    <template #paginatorend>
      <span>{{ rows.length }} {{ rows.length === 1 ? 'decision' : 'decisions' }}</span>
    </template>
  </DataTable>
</template>

<script setup lang="ts">
import { computed } from 'vue';
import Column from 'primevue/column';
import DataTable from 'primevue/datatable';
import Tag from 'primevue/tag';
import {
  PROXY_DECISION_LABELS,
  PROXY_DECISION_SEVERITIES,
  type ProxyDecisionRow,
} from '@/components/resources/portfolio/proxy/ProxySuggestionTypes.ts';

const props = defineProps<{ rows: ProxyDecisionRow[] }>();

const tableRows = computed(() =>
  props.rows.map((row) => ({
    ...row,
    decisionLabel: row.decision ? PROXY_DECISION_LABELS[row.decision] : '',
    severity: row.decision ? PROXY_DECISION_SEVERITIES[row.decision] : undefined,
  }))
);
</script>

<style scoped>
.decision-country {
  font-size: 0.85rem;
  color: var(--p-text-muted-color);
}
.decision-tag {
  white-space: normal;
}
</style>
