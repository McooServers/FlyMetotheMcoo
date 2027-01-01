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
      <slot name="card-header" />
      <slot name="spec-strip" />
      <div direction="row" gap="xs">
        <slot name="hull-gauge" />
        <slot name="fuel-gauge" />
      </div>
      <slot name="spacer" />
      <surface variant="well" direction="column" gap="xs" padding="sm">
        <label role="label">{{ props.host.togglesTitle() }}</label>
        <slot name="toggles-list" />
      </surface>
    </div>
  </form>
</template>
