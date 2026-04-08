<script setup lang="ts">
import { computed, ref } from 'vue'
import DesktopDock from './DesktopDock.vue'
import DesktopWindow from './DesktopWindow.vue'

type AppId = 'raid-matching' | 'matched-groups'

type Player = {
  id: number
  name: string
  itemLevel: number
  role: string
  matched?: boolean
  raidGroupId?: number | null
}

type DesktopApp = {
  id: AppId
  title: string
  iconText: string
}

type WindowState = {
  appId: AppId
  title: string
  z: number
  minimized: boolean
  x: number
  y: number
  width: number
  height: number
  maximized: boolean
  restoreRect?: { x: number; y: number; width: number; height: number }
}

const apps: DesktopApp[] = [
  { id: 'raid-matching', title: 'Raid Matching', iconText: 'RM' },
  { id: 'matched-groups', title: 'Matched Groups', iconText: 'MG' },
]

const zCounter = ref(1)
const windows = ref<WindowState[]>([
  {
    appId: 'raid-matching',
    title: 'Raid Matching',
    z: 1,
    minimized: false,
    x: 80,
    y: 72,
    width: 720,
    height: 420,
    maximized: false,
  },
])

const joinForm = ref<Player>({
  id: 1,
  name: 'Player1',
  itemLevel: 1600,
  role: 'Dealer',
})

const toast = ref<string>('')
const busy = ref(false)

type MatchPhase = 'idle' | 'queued' | 'running' | 'completed' | 'error'
const phase = ref<MatchPhase>('idle')
const phaseDetail = ref<string>('')
const lastJoinAt = ref<number | null>(null)
const pollUntil = ref<number | null>(null)
const polling = ref(false)
let pollTimer: number | null = null
let inFlight: AbortController | null = null

const groups = ref<Player[]>([])
const groupsBusy = ref(false)

const groupsByRaidId = computed(() => {
  const map = new Map<number, Player[]>()
  for (const p of groups.value) {
    const id = p.raidGroupId ?? -1
    if (id === -1) continue
    const list = map.get(id) ?? []
    list.push(p)
    map.set(id, list)
  }
  return Array.from(map.entries())
    .sort((a, b) => a[0] - b[0])
    .map(([raidGroupId, players]) => ({ raidGroupId, players }))
})

async function api<T>(url: string, init?: RequestInit): Promise<T> {
  inFlight?.abort()
  inFlight = new AbortController()

  const res = await fetch(url, {
    headers: {
      'Content-Type': 'application/json',
      ...(init?.headers ?? {}),
    },
    signal: inFlight.signal,
    ...init,
  })

  if (!res.ok) {
    const text = await res.text().catch(() => '')
    throw new Error(text || `HTTP ${res.status}`)
  }

  const contentType = res.headers.get('content-type') || ''
  if (contentType.includes('application/json')) {
    return (await res.json()) as T
  }
  return (await res.text()) as T
}

async function joinQueue() {
  busy.value = true
  toast.value = ''
  try {
    phase.value = 'idle'
    phaseDetail.value = ''
    const message = await api<string>('/api/match/join', {
      method: 'POST',
      body: JSON.stringify(joinForm.value),
    })
    toast.value = message
    phase.value = 'queued'
    lastJoinAt.value = Date.now()
  } catch (e) {
    toast.value = e instanceof Error ? e.message : String(e)
    phase.value = 'error'
    phaseDetail.value = toast.value
  } finally {
    busy.value = false
  }
}

async function runMatching() {
  busy.value = true
  toast.value = ''
  try {
    stopPolling()
    phase.value = 'running'
    phaseDetail.value = 'Running matching engine...'
    const message = await api<string>('/api/match/run', { method: 'POST' })
    toast.value = message
    startPollingGroups({ timeoutMs: 25_000, intervalMs: 1200 })
  } catch (e) {
    toast.value = e instanceof Error ? e.message : String(e)
    phase.value = 'error'
    phaseDetail.value = toast.value
  } finally {
    busy.value = false
  }
}

async function loadGroups() {
  groupsBusy.value = true
  toast.value = ''
  try {
    groups.value = await api<Player[]>('/api/match/groups')
    openApp('matched-groups')
  } catch (e) {
    toast.value = e instanceof Error ? e.message : String(e)
  } finally {
    groupsBusy.value = false
  }
}

function startPollingGroups(opts: { timeoutMs: number; intervalMs: number }) {
  stopPolling()
  polling.value = true
  pollUntil.value = Date.now() + opts.timeoutMs
  openApp('matched-groups')

  const tick = async () => {
    if (!polling.value) return
    if (pollUntil.value && Date.now() > pollUntil.value) {
      polling.value = false
      phase.value = 'error'
      phaseDetail.value = 'Timeout: no matched groups yet.'
      return
    }

    try {
      groups.value = await api<Player[]>('/api/match/groups')
      const hasAny = groups.value.length > 0
      if (hasAny) {
        polling.value = false
        phase.value = 'completed'
        phaseDetail.value = `Matched players: ${groups.value.length}`
        return
      }
    } catch (e) {
      polling.value = false
      phase.value = 'error'
      phaseDetail.value = e instanceof Error ? e.message : String(e)
      return
    }

    pollTimer = window.setTimeout(tick, opts.intervalMs)
  }

  tick()
}

function stopPolling() {
  polling.value = false
  pollUntil.value = null
  if (pollTimer != null) {
    window.clearTimeout(pollTimer)
    pollTimer = null
  }
}

function openApp(appId: AppId) {
  const existing = windows.value.find(w => w.appId === appId)
  if (existing) {
    existing.minimized = false
    focusWindow(appId)
    return
  }

  zCounter.value += 1
  const app = apps.find(a => a.id === appId)

  const offset = windows.value.length * 24
  windows.value.push({
    appId,
    title: app?.title ?? appId,
    z: zCounter.value,
    minimized: false,
    x: 80 + offset,
    y: 72 + offset,
    width: 720,
    height: 420,
    maximized: false,
  })
}

function closeWindow(appId: AppId) {
  windows.value = windows.value.filter(w => w.appId !== appId)
}

function minimizeWindow(appId: AppId) {
  const w = windows.value.find(x => x.appId === appId)
  if (!w) return
  w.minimized = true
}

function focusWindow(appId: AppId) {
  const w = windows.value.find(x => x.appId === appId)
  if (!w) return
  zCounter.value += 1
  w.z = zCounter.value
}

function updateRect(
  appId: AppId,
  rect: { x: number; y: number; width: number; height: number },
) {
  const w = windows.value.find(x => x.appId === appId)
  if (!w) return
  w.x = rect.x
  w.y = rect.y
  w.width = rect.width
  w.height = rect.height
}

function toggleMaximize(appId: AppId) {
  const w = windows.value.find(x => x.appId === appId)
  if (!w) return

  if (!w.maximized) {
    w.restoreRect = { x: w.x, y: w.y, width: w.width, height: w.height }
    w.maximized = true
    w.x = 16
    w.y = 48
    w.width = Math.max(320, window.innerWidth - 32)
    w.height = Math.max(240, window.innerHeight - 48 - 24)
    focusWindow(appId)
    return
  }

  w.maximized = false
  if (w.restoreRect) {
    w.x = w.restoreRect.x
    w.y = w.restoreRect.y
    w.width = w.restoreRect.width
    w.height = w.restoreRect.height
  }
  focusWindow(appId)
}

const visibleWindows = computed(() => windows.value.filter(w => !w.minimized).sort((a, b) => a.z - b.z))
</script>

<template>
  <div class="relative min-h-[100svh] w-full overflow-hidden bg-gradient-to-b from-zinc-900 via-zinc-900 to-black text-zinc-100">
    <div class="pointer-events-none absolute inset-0 opacity-30 [background:radial-gradient(circle_at_20%_10%,rgba(99,102,241,0.35),transparent_50%),radial-gradient(circle_at_80%_30%,rgba(168,85,247,0.25),transparent_45%),radial-gradient(circle_at_50%_80%,rgba(34,197,94,0.12),transparent_50%)]" />

    <div class="relative h-[100svh] w-full">
      <header class="flex h-10 items-center justify-between px-4 text-xs text-zinc-200">
        <div class="flex items-center gap-2">
          <div class="h-2 w-2 rounded-full bg-emerald-400" />
          <span class="font-medium tracking-wide">Matching Desktop</span>
        </div>
        <div class="text-zinc-400">dev</div>
      </header>

      <main class="relative h-[calc(100svh-40px)]">
        <DesktopWindow
          v-for="w in visibleWindows"
          :key="w.appId"
          :title="w.title"
          :z-index="w.z"
          :x="w.x"
          :y="w.y"
          :width="w.width"
          :height="w.height"
          :maximized="w.maximized"
          @close="closeWindow(w.appId)"
          @minimize="minimizeWindow(w.appId)"
          @focus="focusWindow(w.appId)"
          @toggle-maximize="toggleMaximize(w.appId)"
          @update-rect="rect => updateRect(w.appId, rect)"
        >
          <div v-if="w.appId === 'raid-matching'" class="space-y-4">
            <div class="text-lg font-semibold">Raid Matching</div>
            <div class="text-sm text-zinc-300">
              버튼을 누르면 <code class="rounded bg-white/10 px-1 py-0.5">/api/match/join</code> 으로 등록하고,
              이후 <code class="rounded bg-white/10 px-1 py-0.5">/api/match/run</code> 을 호출해 매칭을 실행할 예정입니다.
            </div>

            <div class="grid grid-cols-1 gap-3 rounded-xl border border-white/10 bg-white/5 p-3 sm:grid-cols-2">
              <label class="space-y-1">
                <div class="text-xs text-zinc-300">id</div>
                <input
                  v-model.number="joinForm.id"
                  type="number"
                  class="w-full rounded-lg border border-white/10 bg-black/30 px-3 py-2 text-sm text-white outline-none focus:border-indigo-400/60"
                />
              </label>
              <label class="space-y-1">
                <div class="text-xs text-zinc-300">name</div>
                <input
                  v-model="joinForm.name"
                  type="text"
                  class="w-full rounded-lg border border-white/10 bg-black/30 px-3 py-2 text-sm text-white outline-none focus:border-indigo-400/60"
                />
              </label>
              <label class="space-y-1">
                <div class="text-xs text-zinc-300">itemLevel</div>
                <input
                  v-model.number="joinForm.itemLevel"
                  type="number"
                  class="w-full rounded-lg border border-white/10 bg-black/30 px-3 py-2 text-sm text-white outline-none focus:border-indigo-400/60"
                />
              </label>
              <label class="space-y-1">
                <div class="text-xs text-zinc-300">role</div>
                <select
                  v-model="joinForm.role"
                  class="w-full rounded-lg border border-white/10 bg-black/30 px-3 py-2 text-sm text-white outline-none focus:border-indigo-400/60"
                >
                  <option>Tank</option>
                  <option>Healer</option>
                  <option>Dealer</option>
                </select>
              </label>
            </div>

            <div class="grid grid-cols-1 gap-3 sm:grid-cols-3">
              <button
                class="rounded-lg bg-indigo-500/90 px-4 py-2 text-sm font-medium text-white shadow hover:bg-indigo-500 disabled:opacity-60"
                :disabled="busy"
                @click="joinQueue"
              >
                Join Queue
              </button>
              <button
                class="rounded-lg bg-white/10 px-4 py-2 text-sm font-medium text-white shadow hover:bg-white/15 disabled:opacity-60"
                :disabled="busy || phase === 'running'"
                @click="runMatching"
              >
                <span v-if="phase !== 'running'">Run Matching</span>
                <span v-else class="inline-flex items-center gap-2">
                  <span
                    class="inline-block h-4 w-4 animate-spin rounded-full border-2 border-white/30 border-t-white"
                  />
                  Running
                </span>
              </button>
              <button
                class="rounded-lg bg-white/10 px-4 py-2 text-sm font-medium text-white shadow hover:bg-white/15 disabled:opacity-60"
                :disabled="groupsBusy"
                @click="loadGroups"
              >
                View Groups
              </button>
            </div>

            <div class="flex flex-wrap items-center gap-2">
              <span
                class="rounded-full border px-3 py-1 text-xs"
                :class="
                  phase === 'queued'
                    ? 'border-indigo-400/30 bg-indigo-500/10 text-indigo-200'
                    : phase === 'running'
                      ? 'border-amber-400/30 bg-amber-500/10 text-amber-200'
                      : phase === 'completed'
                        ? 'border-emerald-400/30 bg-emerald-500/10 text-emerald-200'
                        : phase === 'error'
                          ? 'border-red-400/30 bg-red-500/10 text-red-200'
                          : 'border-white/10 bg-white/5 text-zinc-200'
                "
              >
                {{ phase.toUpperCase() }}
              </span>

              <span v-if="phaseDetail" class="text-xs text-zinc-300">{{ phaseDetail }}</span>

              <button
                v-if="polling"
                class="ml-auto rounded-lg bg-white/10 px-3 py-1.5 text-xs font-medium text-white shadow hover:bg-white/15"
                @click="stopPolling"
              >
                Cancel
              </button>
            </div>

            <div v-if="toast" class="rounded-xl border border-white/10 bg-white/5 p-3 text-sm text-zinc-200">
              {{ toast }}
            </div>
          </div>

          <div v-else-if="w.appId === 'matched-groups'" class="space-y-3">
            <div class="text-lg font-semibold">Matched Groups</div>
            <div class="text-sm text-zinc-300">
              GET <code class="rounded bg-white/10 px-1 py-0.5">/api/match/groups</code>
            </div>

            <div v-if="polling" class="rounded-xl border border-white/10 bg-white/5 p-3 text-sm text-zinc-200">
              <div class="flex items-center justify-between gap-3">
                <div class="inline-flex items-center gap-2">
                  <span class="inline-block h-4 w-4 animate-spin rounded-full border-2 border-white/30 border-t-white" />
                  Waiting for results...
                </div>
                <button
                  class="rounded-lg bg-white/10 px-3 py-1.5 text-xs font-medium text-white shadow hover:bg-white/15"
                  @click="stopPolling"
                >
                  Stop
                </button>
              </div>
            </div>

            <div class="overflow-hidden rounded-xl border border-white/10">
              <table class="w-full table-fixed text-left text-sm">
                <thead class="bg-white/5 text-zinc-200">
                  <tr>
                    <th class="w-20 px-3 py-2 font-medium">id</th>
                    <th class="px-3 py-2 font-medium">name</th>
                    <th class="w-28 px-3 py-2 font-medium">role</th>
                    <th class="w-28 px-3 py-2 font-medium">ilvl</th>
                    <th class="w-28 px-3 py-2 font-medium">group</th>
                  </tr>
                </thead>
                <tbody class="divide-y divide-white/10 bg-black/20">
                  <tr v-for="p in groups" :key="`${p.id}-${p.name}`" class="text-zinc-100">
                    <td class="px-3 py-2 text-zinc-200">{{ p.id }}</td>
                    <td class="px-3 py-2">{{ p.name }}</td>
                    <td class="px-3 py-2 text-zinc-200">{{ p.role }}</td>
                    <td class="px-3 py-2 text-zinc-200">{{ p.itemLevel }}</td>
                    <td class="px-3 py-2 text-zinc-200">{{ p.raidGroupId ?? '-' }}</td>
                  </tr>
                  <tr v-if="groups.length === 0">
                    <td class="px-3 py-3 text-zinc-400" colspan="5">No matched players.</td>
                  </tr>
                </tbody>
              </table>
            </div>

            <div v-if="groupsByRaidId.length > 0" class="space-y-2">
              <div class="text-sm font-medium text-zinc-200">By Raid Group</div>
              <div class="grid grid-cols-1 gap-3 md:grid-cols-2">
                <div
                  v-for="g in groupsByRaidId"
                  :key="g.raidGroupId"
                  class="rounded-xl border border-white/10 bg-white/5 p-3"
                >
                  <div class="mb-2 text-sm font-semibold text-zinc-100">RAID_GROUP_{{ g.raidGroupId }}</div>
                  <div class="space-y-1 text-sm text-zinc-200">
                    <div v-for="p in g.players" :key="`${g.raidGroupId}-${p.id}-${p.name}`" class="flex justify-between gap-3">
                      <div class="truncate">{{ p.role }} · {{ p.name }}</div>
                      <div class="text-zinc-400">{{ p.itemLevel }}</div>
                    </div>
                  </div>
                </div>
              </div>
            </div>

            <div class="flex justify-end">
              <button
                class="rounded-lg bg-white/10 px-3 py-2 text-sm font-medium text-white shadow hover:bg-white/15 disabled:opacity-60"
                :disabled="groupsBusy"
                @click="loadGroups"
              >
                Refresh
              </button>
            </div>
          </div>
        </DesktopWindow>
      </main>

      <DesktopDock :apps="apps" @open="openApp" />
    </div>
  </div>
</template>
