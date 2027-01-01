<script setup lang="ts">
interface CameraHost {
  shortcutLabel(): string
  hintOne(): string
  hintTwo(): string
}

const props = defineProps<{
  host: CameraHost
}>()
</script>

<template>
  <form theme="soft">
    <div direction="column" gap="sm" padding="md">
      <surface variant="card" direction="column" gap="xs" padding="sm">
        <slot name="camera-toggles" />
      </surface>
      <surface variant="well" direction="row" align="center" gap="sm" padding="sm">
        <label role="label" grow="1">{{ props.host.shortcutLabel() }}</label>
        <slot name="camera-keybind" />
      </surface>
      <div direction="column" gap="xxs">
        <label role="label">{{ props.host.hintOne() }}</label>
        <label role="label">{{ props.host.hintTwo() }}</label>
      </div>
    </div>
  </form>
</template>
