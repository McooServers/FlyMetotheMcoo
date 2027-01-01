<script setup lang="ts">
interface StatsHost {
  vehicleName(): string
  kpi1Title(): string
  kpi1Value(): string
  kpi2Title(): string
  kpi2Value(): string
  kpi3Title(): string
  kpi3Value(): string
  kpi4Title(): string
  kpi4Value(): string
  kpi5Title(): string
  kpi5Value(): string
  kpi6Title(): string
  kpi6Value(): string
}

const props = defineProps<{
  host: StatsHost
}>()
</script>

<template>
  <form theme="soft">
    <div direction="column" gap="sm" padding="md">
      <div direction="row" align="center" gap="sm">
        <label role="heading" grow="1">{{ props.host.vehicleName() }}</label>
        <slot name="type-badge" />
      </div>
      <div direction="row" gap="sm" align="stretch" grow="1">
        <div direction="column" gap="xs" grow="1">
          <div direction="row" gap="xs" grow="1">
            <surface variant="card" direction="column" gap="xxs" padding="sm" grow="1">
              <label role="label">{{ props.host.kpi1Title() }}</label>
              <label role="heading">{{ props.host.kpi1Value() }}</label>
            </surface>
            <surface variant="card" direction="column" gap="xxs" padding="sm" grow="1">
              <label role="label">{{ props.host.kpi2Title() }}</label>
              <label role="heading">{{ props.host.kpi2Value() }}</label>
            </surface>
          </div>
          <div direction="row" gap="xs" grow="1">
            <surface variant="card" direction="column" gap="xxs" padding="sm" grow="1">
              <label role="label">{{ props.host.kpi3Title() }}</label>
              <label role="heading">{{ props.host.kpi3Value() }}</label>
            </surface>
            <surface variant="card" direction="column" gap="xxs" padding="sm" grow="1">
              <label role="label">{{ props.host.kpi4Title() }}</label>
              <label role="heading">{{ props.host.kpi4Value() }}</label>
            </surface>
          </div>
          <div direction="row" gap="xs" grow="1">
            <surface variant="card" direction="column" gap="xxs" padding="sm" grow="1">
              <label role="label">{{ props.host.kpi5Title() }}</label>
              <label role="heading">{{ props.host.kpi5Value() }}</label>
            </surface>
            <surface variant="card" direction="column" gap="xxs" padding="sm" grow="1">
              <label role="label">{{ props.host.kpi6Title() }}</label>
              <label role="heading">{{ props.host.kpi6Value() }}</label>
            </surface>
          </div>
        </div>
        <slot name="radar-panel" />
      </div>
    </div>
  </form>
</template>
