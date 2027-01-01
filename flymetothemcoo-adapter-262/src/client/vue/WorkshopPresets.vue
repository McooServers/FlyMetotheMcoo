<script setup lang="ts">
const props = defineProps<{
  nameLabel: string
  nameHint: string
}>()
</script>

<template>
  <form theme="soft">
    <div direction="column" class="presets">
      <div direction="column" class="section">
        <slot name="official-heading" />
        <slot name="official-grid" />
      </div>
      <div direction="column" class="section">
        <slot name="custom-heading" />
        <div direction="row" class="name-row">
          <label role="label" class="caption">{{ props.nameLabel }}</label>
          <slot name="name-field" />
          <label role="label" class="caption">{{ props.nameHint }}</label>
        </div>
      </div>
      <slot name="custom-slots" />
    </div>
  </form>
</template>

<style scoped>
.presets {
  flex-grow: 1;
  align-items: stretch;
  justify-content: space-between;
  gap: 0;
}
.section {
  align-items: stretch;
  flex-shrink: 0;
  gap: var(--space-xs);
}
.name-row {
  align-items: center;
  gap: var(--space-sm);
}
.caption {
  flex-grow: 1;
  min-width: 0;
}
</style>
