<template>
  <template v-if="!isProduction">
    <div class="non-production-banner" role="alert" data-test="non-production-banner">
      <i class="pi pi-exclamation-triangle" aria-hidden="true" />
      <span class="non-production-banner-text">
        This is <strong>not</strong> the production environment ({{ hostname }}).
      </span>
    </div>
    <!-- Spacer which reserves the space of the fixed banner so that no content is hidden behind it -->
    <div class="non-production-banner-spacer" />
  </template>
</template>

<script setup lang="ts">
import { onUnmounted } from 'vue';
import { isProductionEnvironment } from '@/utils/EnvironmentUtils';

const hostname = globalThis.location.hostname;
const isProduction = isProductionEnvironment(hostname);

if (!isProduction) {
  // Lets the fixed header and other fixed elements offset themselves by the height of the banner
  document.documentElement.style.setProperty('--non-prod-banner-height', '2rem');
}

onUnmounted(() => {
  document.documentElement.style.removeProperty('--non-prod-banner-height');
});
</script>

<style scoped>
.non-production-banner {
  position: fixed;
  top: 0;
  left: 0;
  width: 100%;
  height: var(--non-prod-banner-height);
  z-index: 101;
  display: flex;
  align-items: center;
  justify-content: center;
  gap: var(--spacing-xs);
  background-color: var(--p-orange-500, #ff6b00);
  color: #000;
  font-size: var(--font-size-sm);
  text-align: center;
  padding: 0 var(--spacing-xs);
  box-sizing: border-box;
}

.non-production-banner-text {
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.non-production-banner-spacer {
  height: var(--non-prod-banner-height);
}
</style>
