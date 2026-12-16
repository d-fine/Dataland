<template>
  <div class="proxy-suggestions" data-test="proxy-suggestions-dialog">
    <div v-if="flow.state.value === 'loading'" class="centered" data-test="proxy-suggestions-loading">
      <DatalandProgressSpinner font-size="2rem" />
      <h2>Searching for proxy suggestions</h2>
      <p>
        We're finding a suitable proxy for each company in this portfolio.<br />
        This can take up to 5 minutes.
      </p>
      <div class="info-boxes">
        <div class="info-box">
          <strong>Continue in the background</strong>
          <span>You can close this window at any time. Reopen Proxy Suggestions to see the search or its results.</span>
        </div>
        <div class="info-box">
          <strong>Review at your own pace</strong>
          <span>Decide company by company. Unselected suggestions stay available for later.</span>
        </div>
      </div>
      <Button label="CLOSE WINDOW" icon="pi pi-times" variant="outlined" severity="contrast" @click="closeDialog" />
    </div>

    <div v-else-if="flow.state.value === 'error'" class="centered" data-test="proxy-suggestions-error">
      <h2>Proxy suggestions unavailable</h2>
      <Message severity="error">{{ flow.errorMessage.value }}</Message>
      <div class="button-row">
        <Button label="TRY AGAIN" icon="pi pi-refresh" data-test="proxy-suggestions-retry" @click="flow.load()" />
        <Button label="CLOSE WINDOW" icon="pi pi-times" variant="outlined" severity="contrast" @click="closeDialog" />
      </div>
    </div>

    <div v-else-if="flow.state.value === 'review'" data-test="proxy-suggestions-review">
      <div class="review-header">
        <div>
          <p>
            Choose one option per row; click a selected option again to clear it. Select
            <strong>Apply Decisions</strong>
            to update the portfolio based on your choices. Unselected companies remain available for later review.
          </p>
        </div>
        <div class="button-row">
          <Button
            label="CANCEL"
            icon="pi pi-times"
            variant="outlined"
            severity="contrast"
            data-test="proxy-suggestions-cancel"
            :disabled="flow.isApplying.value"
            @click="closeDialog"
          />
          <Button
            label="APPLY DECISIONS"
            icon="pi pi-check"
            severity="success"
            data-test="proxy-suggestions-apply"
            :disabled="flow.numberOfReviewed.value === 0"
            :loading="flow.isApplying.value"
            @click="flow.apply()"
          />
        </div>
      </div>
      <Message v-if="flow.applyErrorMessage.value" severity="error" data-test="proxy-suggestions-apply-error">
        {{ flow.applyErrorMessage.value }}
      </Message>
      <ProxySuggestionsReviewTable
        :rows="flow.reviewRows.value"
        :selections="flow.selections.value"
        :number-of-reviewed="flow.numberOfReviewed.value"
        @select="flow.setSelection"
      />
    </div>

    <div v-else-if="flow.state.value === 'applied'" class="centered" data-test="proxy-suggestions-summary">
      <i class="pi pi-check-circle success-icon" />
      <h2>Decisions applied</h2>
      <p data-test="proxy-suggestions-summary-text">
        {{ flow.appliedRows.value.length }}
        {{ flow.appliedRows.value.length === 1 ? 'decision has' : 'decisions have' }} been applied to the portfolio.
        <template v-if="flow.numberOfRemaining.value > 0">
          {{ flow.numberOfRemaining.value }}
          {{ flow.numberOfRemaining.value === 1 ? 'suggestion is' : 'suggestions are' }} still open for review.
        </template>
      </p>
      <div class="table-wrapper">
        <ProxyDecisionsTable :rows="flow.appliedRows.value" />
      </div>
      <div class="button-row">
        <Button
          v-if="flow.numberOfRemaining.value > 0"
          label="REVIEW REMAINING"
          icon="pi pi-arrow-right"
          data-test="proxy-suggestions-continue"
          @click="flow.continueReview()"
        />
        <Button
          label="CLOSE WINDOW"
          icon="pi pi-times"
          variant="outlined"
          severity="contrast"
          data-test="proxy-suggestions-close"
          @click="closeDialog"
        />
      </div>
    </div>

    <div v-else class="centered" data-test="proxy-suggestions-all-done">
      <i class="pi pi-check-circle success-icon" />
      <h2>All current suggestions have been resolved</h2>
      <p>
        There are no proxy suggestions left to review for this portfolio. New suggestions will appear here when they
        become available.
      </p>
      <div v-if="flow.pastDecisionRows.value.length > 0" class="overview-card" data-test="proxy-decisions-overview">
        <button
          type="button"
          class="overview-header"
          :aria-expanded="isOverviewExpanded"
          data-test="proxy-decisions-toggle"
          @click="isOverviewExpanded = !isOverviewExpanded"
        >
          <span class="overview-title">
            <strong>Decisions overview</strong>
            <span class="overview-subtitle" data-test="proxy-decisions-count">
              {{ flow.pastDecisionRows.value.length }}
              {{ flow.pastDecisionRows.value.length === 1 ? 'decision' : 'decisions' }} made
            </span>
          </span>
          <i :class="isOverviewExpanded ? 'pi pi-chevron-up' : 'pi pi-chevron-down'" />
        </button>
        <ProxyDecisionsTable v-if="isOverviewExpanded" :rows="flow.pastDecisionRows.value" />
      </div>
      <Button
        label="CLOSE WINDOW"
        icon="pi pi-times"
        variant="outlined"
        severity="contrast"
        data-test="proxy-suggestions-close"
        @click="closeDialog"
      />
    </div>
  </div>
</template>

<script setup lang="ts">
import { inject, onMounted, ref, type Ref } from 'vue';
import type { DynamicDialogInstance } from 'primevue/dynamicdialogoptions';
import Button from 'primevue/button';
import Message from 'primevue/message';
import DatalandProgressSpinner from '@/components/general/DatalandProgressSpinner.vue';
import ProxyDecisionsTable from '@/components/resources/portfolio/proxy/ProxyDecisionsTable.vue';
import ProxySuggestionsReviewTable from '@/components/resources/portfolio/proxy/ProxySuggestionsReviewTable.vue';
import { useProxySuggestionsFlow } from '@/components/resources/portfolio/proxy/useProxySuggestionsFlow.ts';

const dialogRef = inject<Ref<DynamicDialogInstance>>('dialogRef');
const portfolioId = dialogRef?.value.data?.portfolioId as string;
const flow = useProxySuggestionsFlow(portfolioId);
const isOverviewExpanded = ref(false);

onMounted(() => {
  void flow.load();
});

/**
 * Closes the dialog.
 */
function closeDialog(): void {
  dialogRef?.value.close();
}
</script>

<style scoped>
.proxy-suggestions {
  min-height: 24rem;
}
.centered {
  display: flex;
  flex-direction: column;
  align-items: center;
  text-align: center;
  gap: 1rem;
  padding: 2rem 1rem;
}
.info-boxes {
  display: flex;
  flex-wrap: wrap;
  justify-content: center;
  gap: 1rem;
}
.info-box {
  display: flex;
  flex-direction: column;
  gap: 0.25rem;
  max-width: 20rem;
  padding: 1rem;
  text-align: left;
  border: 1px solid var(--p-content-border-color);
  border-radius: var(--p-content-border-radius);
  font-size: 0.9rem;
}
.review-header {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  gap: 1rem;
  margin-bottom: 1rem;
}
.review-header h2 {
  margin: 0 0 0.5rem;
}
.button-row {
  display: flex;
  gap: 0.75rem;
  flex-wrap: wrap;
  justify-content: center;
}
.success-icon {
  font-size: 3rem;
  color: var(--p-green-500);
}
.table-wrapper {
  width: 100%;
  max-width: 60rem;
  text-align: left;
}
.overview-card {
  width: 100%;
  max-width: 60rem;
  text-align: left;
  border: 1px solid var(--p-content-border-color);
  border-radius: var(--p-content-border-radius);
  overflow: hidden;
}
.overview-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  width: 100%;
  padding: 1rem;
  background: none;
  border: none;
  cursor: pointer;
  color: inherit;
  font: inherit;
  text-align: left;
}
.overview-title {
  display: flex;
  flex-direction: column;
}
.overview-subtitle {
  font-size: 0.85rem;
  color: var(--p-text-muted-color);
}
</style>
