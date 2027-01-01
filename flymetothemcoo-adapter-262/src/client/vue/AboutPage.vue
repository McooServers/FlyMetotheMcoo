<script setup lang="ts">
interface AboutHost {
  introHeading(): string
  licenseHeading(): string
  creditsHeading(): string
  authorsLine(): string
}

const props = defineProps<{
  host: AboutHost
}>()
</script>

<template>
  <form theme="soft">
    <div direction="column" align="center" gap="md" padding="lg">
      <slot name="brand-hero" />
      <div direction="row" gap="md" align="stretch">
        <surface variant="card" direction="column" gap="xs" padding="md" grow="1">
          <label role="heading">{{ props.host.introHeading() }}</label>
          <slot name="intro-body" />
        </surface>
        <surface variant="card" direction="column" gap="xs" padding="md" grow="1">
          <label role="heading">{{ props.host.licenseHeading() }}</label>
          <slot name="license-body" />
          <label role="heading">{{ props.host.creditsHeading() }}</label>
          <slot name="credits-body" />
        </surface>
      </div>
      <label role="label">{{ props.host.authorsLine() }}</label>
    </div>
  </form>
</template>
