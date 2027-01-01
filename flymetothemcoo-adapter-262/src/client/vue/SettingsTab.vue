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
      <surface class="glass" direction="column" gap="xs" padding="md" grow="1">
        <label role="heading">{{ props.host.col1Title() }}</label>
        <slot name="col1-body" />
      </surface>
      <surface class="glass" direction="column" gap="xs" padding="md" grow="1">
        <label role="heading">{{ props.host.col2Title() }}</label>
        <slot name="col2-body" />
      </surface>
      <surface class="glass" direction="column" gap="xs" padding="md" grow="1">
        <label role="heading">{{ props.host.col3Title() }}</label>
        <slot name="col3-body" />
        <button variant="secondary" @click="onResetKeys">
          {{ props.host.resetKeysLabel() }}
        </button>
      </surface>
    </div>
  </form>
</template>

<style scoped>
.glass {
  border-radius: var(--radius-lg);
  background: var(--material-glass);
  border: var(--border-glass);
  box-shadow: var(--shadow-floating);
}
</style>
