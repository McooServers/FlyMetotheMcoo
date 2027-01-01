<script setup lang="ts">
interface TuningShellHost {
  workshopTitle(): string
}

const props = defineProps<{
  host: TuningShellHost
}>()
</script>

<template>
  <form theme="soft">
    <div direction="row" gap="md" align="stretch" grow="1">
      <slot name="left-column" />
      <slot name="right-panel" />
    </div>
  </form>
</template>
