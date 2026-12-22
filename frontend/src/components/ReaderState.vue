<script setup>
import { CircleAlert, LoaderCircle } from "lucide-vue-next";

defineProps({
  icon: [Object, Function],
  title: { type: String, required: true },
  description: String,
  action: String,
  busy: Boolean,
  error: Boolean,
});
defineEmits(["action"]);
</script>

<template>
  <section class="reader-state reader-sheet">
    <div :role="error ? 'alert' : 'status'">
      <div class="symbol" :class="{ warn: error }" aria-hidden="true">
        <LoaderCircle v-if="busy" class="motion-safe:animate-spin" />
        <CircleAlert v-else-if="error" />
        <component v-else :is="icon" />
      </div>
      <h2>{{ title }}</h2>
      <p v-if="description">{{ description }}</p>
    </div>
    <slot />
    <button v-if="action" type="button" class="action-blue" @click="$emit('action')">{{ action }}</button>
  </section>
</template>

<style scoped>
.reader-state {
  display: grid; justify-items: center; align-content: center; gap: 22px;
  text-align: center; padding: clamp(44px, 8vh, 82px) 22px; text-wrap: balance; word-break: keep-all; overflow-wrap: anywhere;
}
.symbol {
  display: grid; place-items: center; width: 62px; height: 62px;
  background: var(--tint); color: var(--blue); border-radius: 22px; margin: 0 auto 20px;
}
.symbol.warn { color: var(--danger); background: color-mix(in srgb, var(--danger) 10%, transparent); }
.symbol svg { width: 29px; height: 29px; stroke-width: 1.85; }
h2 { color: var(--ink); font-size: clamp(19px, 3vw, 22px); font-weight: 740; line-height: 1.4; }
p { margin: 8px auto 0; color: var(--secondary); font-size: 15px; line-height: 1.6; max-width: 36em; }
button { font-size: 15px; min-width: 136px; padding-inline: 22px; }
</style>
