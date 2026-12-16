<template>
  <router-link :to="`/companies/${companyId}`" target="_blank" class="proxy-company-link">{{ name }}</router-link>
</template>

<script setup lang="ts">
defineProps<{ companyId: string; name: string }>();
</script>

<style scoped>
.proxy-company-link {
  color: var(--p-primary-color);
  text-decoration: none;
}
.proxy-company-link:hover {
  text-decoration: underline;
}
</style>
