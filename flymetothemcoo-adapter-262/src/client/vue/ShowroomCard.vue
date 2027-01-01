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
    <div direction="column" gap="sm" padding="sm">
      <slot name="card-background" />
      <slot name="card-header" />
      <slot name="spec-strip" />
      <div direction="row" align="stretch" gap="sm" grow="1">
        <slot name="hull-gauge" />
        <slot name="fuel-gauge" />
      </div>
      <div direction="column" gap="xs" padding="sm">
        <slot name="quick-background" />
        <label role="heading">{{ props.host.togglesTitle() }}</label>
        <slot name="toggles-list" />
      </div>
    </div>
  </form>
</template>
