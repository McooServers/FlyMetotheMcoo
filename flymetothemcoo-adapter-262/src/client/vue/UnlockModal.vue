<script setup lang="ts">
interface UnlockHost {
  vehicleName(): string
  vehicleTypeLabel(): string
  materialHeader(): string
  unlockLabel(): string
  unlockDisabled(): boolean
  submitLabel(): string
  submitDisabled(): boolean
  craftLabel(): string
  craftDisabled(): boolean
  onUnlock(): void
  onSubmit(): void
  onCraft(): void
}

const props = defineProps<{
  host: UnlockHost
}>()

function onUnlock() {
  props.host.onUnlock()
}

function onSubmit() {
  props.host.onSubmit()
}

function onCraft() {
  props.host.onCraft()
}
</script>

<template>
  <form theme="soft">
    <div direction="column" gap="sm" padding="md" class="body">
      <div direction="row" align="center" gap="sm">
        <label role="heading" grow="1">{{ props.host.vehicleName() }}</label>
        <label role="label">{{ props.host.vehicleTypeLabel() }}</label>
      </div>
      <slot name="description-box" />
      <surface class="tray" variant="card" direction="column" gap="xs" padding="sm">
        <slot name="xp-badge" />
        <label role="label">{{ props.host.materialHeader() }}</label>
        <slot name="material-slots" />
      </surface>
      <div direction="column" gap="xs">
        <button variant="secondary" :disabled="props.host.unlockDisabled()" @click="onUnlock">
          {{ props.host.unlockLabel() }}
        </button>
        <div direction="row" gap="xs">
          <button variant="primary" grow="1" :disabled="props.host.submitDisabled()" @click="onSubmit">
            {{ props.host.submitLabel() }}
          </button>
          <button variant="primary" grow="1" :disabled="props.host.craftDisabled()" @click="onCraft">
            {{ props.host.craftLabel() }}
          </button>
        </div>
      </div>
    </div>
  </form>
</template>

<style scoped>
.body {
  justify-content: space-between;
  align-items: stretch;
}
.tray {
  border-radius: var(--radius-md);
  background: var(--material-well);
  border: var(--border-inset);
}
</style>
