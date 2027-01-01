<script setup lang="ts">
interface AppearanceShellHost {
  workshopTitle(): string
}

const props = defineProps<{
  host: AppearanceShellHost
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
