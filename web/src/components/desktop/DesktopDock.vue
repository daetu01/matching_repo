<script setup lang="ts">
import { ref } from 'vue'

type AppId = 'raid-matching' | 'matched-groups'

type DesktopApp = {
  id: AppId
  title: string
  iconText: string
}

defineProps<{ apps: DesktopApp[] }>()

defineEmits<{ (e: 'open', appId: AppId): void }>()

const hoverId = ref<AppId | null>(null)
</script>

<template>
  <div class="pointer-events-none absolute inset-x-0 bottom-4 flex justify-center">
    <div
      class="pointer-events-auto flex items-end gap-2 rounded-2xl border border-white/15 bg-black/35 px-3 py-2 shadow-xl backdrop-blur"
    >
      <button
        v-for="app in apps"
        :key="app.id"
        class="group relative flex h-12 w-12 items-center justify-center rounded-xl bg-white/10 text-sm font-semibold text-white shadow hover:bg-white/15 active:scale-95"
        :aria-label="app.title"
        @click="$emit('open', app.id)"
        @mouseenter="hoverId = app.id"
        @mouseleave="hoverId = null"
      >
        <span
          class="transition-transform duration-150"
          :class="hoverId === app.id ? 'scale-125' : 'scale-100'"
        >
          {{ app.iconText }}
        </span>

        <div
          class="pointer-events-none absolute -top-8 left-1/2 -translate-x-1/2 whitespace-nowrap rounded-md border border-white/10 bg-black/60 px-2 py-1 text-[11px] text-zinc-100 opacity-0 backdrop-blur transition-opacity"
          :class="hoverId === app.id ? 'opacity-100' : 'opacity-0'"
        >
          {{ app.title }}
        </div>
      </button>
    </div>
  </div>
</template>
