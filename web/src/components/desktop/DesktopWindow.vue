<script setup lang="ts">
import { computed, onBeforeUnmount, ref } from 'vue'

const props = defineProps<{
  title: string
  zIndex: number
  x: number
  y: number
  width: number
  height: number
  maximized: boolean
}>()

const emit = defineEmits<{
  (e: 'close'): void
  (e: 'minimize'): void
  (e: 'focus'): void
  (e: 'toggle-maximize'): void
  (e: 'update-rect', rect: { x: number; y: number; width: number; height: number }): void
}>()

type ResizeDir = 'n' | 's' | 'e' | 'w' | 'ne' | 'nw' | 'se' | 'sw'

const dragging = ref(false)
const resizing = ref(false)
const resizeDir = ref<ResizeDir | null>(null)

const startPointer = ref({ x: 0, y: 0 })
const startRect = ref({ x: 0, y: 0, width: 0, height: 0 })

const minW = 360
const minH = 220

function clamp(n: number, min: number, max: number) {
  return Math.max(min, Math.min(max, n))
}

const style = computed(() => ({
  zIndex: props.zIndex,
  transform: 'translate3d(0,0,0)',
  left: `${props.x}px`,
  top: `${props.y}px`,
  width: `${props.width}px`,
  height: `${props.height}px`,
}))

function onTitlePointerDown(e: PointerEvent) {
  if (props.maximized) return
  dragging.value = true
  startPointer.value = { x: e.clientX, y: e.clientY }
  startRect.value = { x: props.x, y: props.y, width: props.width, height: props.height }
  bindGlobalPointerListeners()
  emit('focus')
}

function onResizePointerDown(dir: ResizeDir, e: PointerEvent) {
  if (props.maximized) return
  resizing.value = true
  resizeDir.value = dir
  startPointer.value = { x: e.clientX, y: e.clientY }
  startRect.value = { x: props.x, y: props.y, width: props.width, height: props.height }
  bindGlobalPointerListeners()
  emit('focus')
}

function onPointerMove(e: PointerEvent) {
  if (!dragging.value && !resizing.value) return

  const dx = e.clientX - startPointer.value.x
  const dy = e.clientY - startPointer.value.y

  if (dragging.value) {
    const nextX = startRect.value.x + dx
    const nextY = startRect.value.y + dy

    emit('update-rect', {
      x: nextX,
      y: nextY,
      width: props.width,
      height: props.height,
    })
    return
  }

  if (resizing.value && resizeDir.value) {
    const dir = resizeDir.value

    let x = startRect.value.x
    let y = startRect.value.y
    let width = startRect.value.width
    let height = startRect.value.height

    if (dir.includes('e')) {
      width = clamp(startRect.value.width + dx, minW, window.innerWidth)
    }
    if (dir.includes('s')) {
      height = clamp(startRect.value.height + dy, minH, window.innerHeight)
    }
    if (dir.includes('w')) {
      const nextW = clamp(startRect.value.width - dx, minW, window.innerWidth)
      x = startRect.value.x + (startRect.value.width - nextW)
      width = nextW
    }
    if (dir.includes('n')) {
      const nextH = clamp(startRect.value.height - dy, minH, window.innerHeight)
      y = startRect.value.y + (startRect.value.height - nextH)
      height = nextH
    }

    emit('update-rect', { x, y, width, height })
  }
}

function endGesture() {
  dragging.value = false
  resizing.value = false
  resizeDir.value = null
  unbindGlobalPointerListeners()
}

function bindGlobalPointerListeners() {
  window.addEventListener('pointermove', onPointerMove)
  window.addEventListener('pointerup', endGesture)
  window.addEventListener('pointercancel', endGesture)
}

function unbindGlobalPointerListeners() {
  window.removeEventListener('pointermove', onPointerMove)
  window.removeEventListener('pointerup', endGesture)
  window.removeEventListener('pointercancel', endGesture)
}

onBeforeUnmount(() => {
  unbindGlobalPointerListeners()
})

function onGreenDblClick() {
  emit('toggle-maximize')
}
</script>

<template>
  <section
    class="absolute rounded-2xl border border-white/15 bg-zinc-950/60 shadow-2xl backdrop-blur"
    :style="style"
    @pointerdown="emit('focus')"
  >
    <header
      class="flex cursor-default select-none items-center justify-between gap-3 border-b border-white/10 px-4 py-3"
      @pointerdown.stop="onTitlePointerDown"
    >
      <div class="flex items-center gap-2">
        <div class="flex items-center gap-2">
          <button
            class="h-3 w-3 rounded-full bg-red-500/90"
            aria-label="close"
            @click.stop="emit('close')"
          />
          <button
            class="h-3 w-3 rounded-full bg-yellow-400/90"
            aria-label="minimize"
            @click.stop="emit('minimize')"
          />
          <button
            class="h-3 w-3 rounded-full bg-emerald-400/60"
            aria-label="toggle maximize"
            @dblclick.stop.prevent="onGreenDblClick"
            @click.stop
          />
        </div>
        <div class="text-sm font-medium text-zinc-100">{{ title }}</div>
      </div>
      <div class="text-xs text-zinc-400">localhost</div>
    </header>

    <div class="h-[calc(100%-52px)] overflow-auto p-4">
      <slot />
    </div>

    <div
      v-if="!maximized"
      class="absolute inset-x-2 bottom-0 h-2 cursor-ns-resize"
      @pointerdown.stop="(e: PointerEvent) => onResizePointerDown('s', e)"
    />
    <div
      v-if="!maximized"
      class="absolute inset-y-2 right-0 w-2 cursor-ew-resize"
      @pointerdown.stop="(e: PointerEvent) => onResizePointerDown('e', e)"
    />
    <div
      v-if="!maximized"
      class="absolute inset-y-2 left-0 w-2 cursor-ew-resize"
      @pointerdown.stop="(e: PointerEvent) => onResizePointerDown('w', e)"
    />
    <div
      v-if="!maximized"
      class="absolute inset-x-2 top-0 h-2 cursor-ns-resize"
      @pointerdown.stop="(e: PointerEvent) => onResizePointerDown('n', e)"
    />

    <div
      v-if="!maximized"
      class="absolute right-0 top-0 h-3 w-3 cursor-nesw-resize"
      @pointerdown.stop="(e: PointerEvent) => onResizePointerDown('ne', e)"
    />
    <div
      v-if="!maximized"
      class="absolute left-0 top-0 h-3 w-3 cursor-nwse-resize"
      @pointerdown.stop="(e: PointerEvent) => onResizePointerDown('nw', e)"
    />
    <div
      v-if="!maximized"
      class="absolute right-0 bottom-0 h-3 w-3 cursor-nwse-resize"
      @pointerdown.stop="(e: PointerEvent) => onResizePointerDown('se', e)"
    />
    <div
      v-if="!maximized"
      class="absolute left-0 bottom-0 h-3 w-3 cursor-nesw-resize"
      @pointerdown.stop="(e: PointerEvent) => onResizePointerDown('sw', e)"
    />
  </section>
</template>
