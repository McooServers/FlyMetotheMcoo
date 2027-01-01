<script setup lang="ts">
interface CatalogHost {
  countLabel(): string
}

const props = defineProps<{
  host: CatalogHost
}>()
</script>

<template>
  <form theme="soft">
    <div direction="column" gap="sm" padding="md">
      <div direction="row" align="center" gap="sm">
        <slot name="search-slot" />
        <slot name="filter-slot" />
        <label role="label">{{ props.host.countLabel() }}</label>
      </div>
      <slot name="cards-viewport" />
    </div>
  </form>
</template>
