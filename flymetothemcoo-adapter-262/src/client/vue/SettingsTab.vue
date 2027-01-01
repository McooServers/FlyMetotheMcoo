<script setup lang="ts">
interface SettingsHost {
  col1Title(): string
  col2Title(): string
  col3Title(): string
  resetKeysLabel(): string
  onResetKeys(): void
}

const props = defineProps<{
  host: SettingsHost
}>()

function onResetKeys() {
  props.host.onResetKeys()
}
</script>

<template>
  <form theme="soft">
    <div direction="row" gap="md" align="stretch">
      <div direction="column" gap="xs" padding="md" grow="1">
        <slot name="display-background" />
        <label role="heading">{{ props.host.col1Title() }}</label>
        <slot name="col1-body" />
      </div>
      <div direction="column" gap="xs" padding="md" grow="1">
        <slot name="controls-background" />
        <label role="heading">{{ props.host.col2Title() }}</label>
        <slot name="col2-body" />
      </div>
      <div direction="column" gap="xs" padding="md" grow="1">
        <slot name="keys-background" />
        <label role="heading">{{ props.host.col3Title() }}</label>
        <slot name="col3-body" />
        <button variant="secondary" @click="onResetKeys">
          {{ props.host.resetKeysLabel() }}
        </button>
      </div>
    </div>
  </form>
</template>
