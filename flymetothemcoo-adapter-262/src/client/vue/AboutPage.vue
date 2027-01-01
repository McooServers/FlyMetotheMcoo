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
    <div direction="column" align="center" gap="md">
      <slot name="brand-hero" />
      <div direction="row" gap="md" align="stretch">
        <div direction="column" gap="xs" padding="md" grow="1">
        <slot name="intro-background" />
          <label role="heading">{{ props.host.introHeading() }}</label>
          <slot name="intro-body" />
        </div>
        <div direction="column" gap="xs" padding="md" grow="1">
        <slot name="credits-background" />
          <label role="heading">{{ props.host.licenseHeading() }}</label>
          <slot name="license-body" />
          <label role="heading">{{ props.host.creditsHeading() }}</label>
          <slot name="credits-body" />
        </div>
      </div>
      <label role="label">{{ props.host.authorsLine() }}</label>
    </div>
  </form>
</template>
