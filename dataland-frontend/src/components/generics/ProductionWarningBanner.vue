<template>
  <template v-if="isBannerVisible">
    <div class="production-warning-banner" role="alert" data-test="production-warning-banner">
      <i class="pi pi-exclamation-triangle" aria-hidden="true" />
      <span class="production-warning-banner-text">
        You are on the <strong>production</strong> environment ({{ hostname }}). Changes you make here are live.
      </span>
    </div>
    <!-- Spacer which reserves the space of the fixed banner so that no content is hidden behind it -->
    <div class="production-warning-banner-spacer" />
  </template>
</template>

<script setup lang="ts">
import { computed, inject, onMounted, onUnmounted, ref, watchEffect } from 'vue';
import type Keycloak from 'keycloak-js';
import { isProductionEnvironment } from '@/utils/EnvironmentUtils';
import { KEYCLOAK_ADMINISTRATIVE_ROLES } from '@/utils/KeycloakRoles';
import { getKeycloakRolesForUser } from '@/utils/KeycloakUtils';

const props = withDefaults(defineProps<{ hostname?: string }>(), {
  hostname: () => globalThis.location.hostname,
});

const getKeycloakPromise = inject<() => Promise<Keycloak>>('getKeycloakPromise');
const isAdministrativeUser = ref(false);
const isBannerVisible = computed(() => isProductionEnvironment(props.hostname) && isAdministrativeUser.value);

onMounted(async () => {
  if (!getKeycloakPromise) return;
  const rolesOfUser = await getKeycloakRolesForUser(getKeycloakPromise);
  isAdministrativeUser.value = rolesOfUser.some((role) => KEYCLOAK_ADMINISTRATIVE_ROLES.includes(role));
});

// Lets the fixed header and other fixed elements offset themselves by the height of the banner
watchEffect(() => {
  if (isBannerVisible.value) {
    document.documentElement.style.setProperty('--production-banner-height', '2rem');
  } else {
    document.documentElement.style.removeProperty('--production-banner-height');
  }
});

onUnmounted(() => {
  document.documentElement.style.removeProperty('--production-banner-height');
});
</script>

<style scoped>
.production-warning-banner {
  position: fixed;
  top: 0;
  left: 0;
  width: 100%;
  height: var(--production-banner-height);
  z-index: 101;
  display: flex;
  align-items: center;
  justify-content: center;
  gap: var(--spacing-xs);
  background-color: var(--p-red-600, #dc2626);
  color: #fff;
  font-size: var(--font-size-sm);
  text-align: center;
  padding: 0 var(--spacing-xs);
  box-sizing: border-box;
}

.production-warning-banner-text {
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.production-warning-banner-spacer {
  height: var(--production-banner-height);
}
</style>
