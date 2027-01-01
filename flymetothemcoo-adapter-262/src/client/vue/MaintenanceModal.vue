<script setup lang="ts">
interface MaintenanceHost {
  vehicleName(): string
  statusSummary(): string
  repairMatLabel(): string
  repairButtonLabel(): string
  repairDisabled(): boolean
  onRepair(): void
  fuelMatLabel(): string
}

const props = defineProps<{
  host: MaintenanceHost
}>()

function onRepair() {
  props.host.onRepair()
}
</script>

<template>
  <form theme="soft">
    <div direction="column" gap="sm" padding="md">
      <div direction="row" align="center" gap="sm">
        <label role="heading" grow="1">{{ props.host.vehicleName() }}</label>
        <label role="label">{{ props.host.statusSummary() }}</label>
      </div>
      <surface variant="card" direction="row" gap="sm" padding="sm" align="center">
        <slot name="hull-gauge" />
        <div direction="column" gap="xs" grow="1">
          <label role="label">{{ props.host.repairMatLabel() }}</label>
          <slot name="repair-slots" />
          <button variant="primary" :disabled="props.host.repairDisabled()" @click="onRepair">
            {{ props.host.repairButtonLabel() }}
          </button>
        </div>
      </surface>
      <surface variant="card" direction="row" gap="sm" padding="sm" align="center">
        <slot name="fuel-gauge" />
        <div direction="column" gap="xs" grow="1">
          <label role="label">{{ props.host.fuelMatLabel() }}</label>
          <slot name="fuel-slots" />
          <slot name="refuel-action" />
        </div>
      </surface>
    </div>
  </form>
</template>
