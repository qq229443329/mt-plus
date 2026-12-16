<template>
  <section class="page-card mtr-card">
    <header v-if="title || $slots.header" class="page-card__header">
      <div class="page-card__title">
        <slot name="header">{{ title }}</slot>
      </div>
      <div class="page-card__extra"><slot name="extra" /></div>
    </header>
    <div class="page-card__body"><slot /></div>
  </section>
</template>

<script setup>
defineProps({
  title: { type: String, default: '' }
})
</script>

<style scoped lang="scss">
.page-card {
  display: flex;
  flex-direction: column;
}

.page-card__header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--mtr-space-4);
  margin-bottom: var(--mtr-space-4);
}

.page-card__title {
  font: var(--mtr-font-h1);
  color: var(--mtr-text-primary);
}

.page-card__extra {
  display: flex;
  align-items: center;
  gap: var(--mtr-space-2);
}
</style>
