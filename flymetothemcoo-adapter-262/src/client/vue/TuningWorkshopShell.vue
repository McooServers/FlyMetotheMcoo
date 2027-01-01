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
    <div direction="column" gap="xs" padding="sm">
      <div direction="row" gap="sm" align="stretch" grow="1">
        <slot name="left-column" />
        <slot name="right-panel" />
      </div>
      <slot name="footer-bar" />
    </div>
  </form>
</template>
