<script setup lang="ts">
interface ShowroomCardHost {
  togglesTitle(): string
}

const props = defineProps<{
  host: ShowroomCardHost
}>()
</script>

<template>
  <form theme="soft">
    <surface class="glass" direction="column" gap="sm" padding="sm">
      <slot name="card-header" />
      <slot name="spec-strip" />
      <div direction="row" align="stretch" gap="sm" grow="1">
        <slot name="hull-gauge" />
        <slot name="fuel-gauge" />
      </div>
      <surface class="quick" direction="column" gap="xs" padding="sm">
        <label role="heading">{{ props.host.togglesTitle() }}</label>
        <slot name="toggles-list" />
      </surface>
    </surface>
  </form>
</template>

<style scoped>
.glass {
  border-radius: var(--radius-lg);
  background: var(--material-glass);
  border: var(--border-glass);
  box-shadow: var(--shadow-floating);
}
.quick {
  border-radius: var(--radius-md);
  background: var(--material-well);
  border: var(--border-inset);
}
</style>
