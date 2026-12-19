import { nextTick, onBeforeUnmount, onMounted, ref, watch, type Ref } from 'vue'
import { onBeforeRouteLeave, onBeforeRouteUpdate } from 'vue-router'
import { scienceApi, type ScienceReading } from './scienceApi'
import type { ReadingMode, ReadingUnit } from './readerApi'
import { errorMessage } from '../../shared/api/client'

function topLine() {
  const toolbar = document.querySelector('.folio-tools')?.getBoundingClientRect().height ?? 0
  return (document.querySelector('.site-header')?.getBoundingClientRect().height || 80) + toolbar + 24
}

// Store Unicode code points to match the server even when a paragraph contains emoji.
export function readingPosition(article: HTMLElement, unit: ReadingUnit) {
  const line = topLine()
  const nodes = article.querySelectorAll<HTMLElement>('[data-block-id]')
  const node = Array.from(nodes).find(el => el.getBoundingClientRect().bottom > line) || nodes[nodes.length - 1]
  const block = node && unit.blocks.find(b => b.id === node.dataset.blockId)
  if (!block) return { offset: 0 }
  const box = node.getBoundingClientRect()
  let offset = 0
  if (box.top < line && box.height > 0) {
    const point = document.caretRangeFromPoint?.(box.left + 2, line)
    if (point && node.contains(point.startContainer)) {
      const range = document.createRange()
      range.selectNodeContents(node)
      range.setEnd(point.startContainer, point.startOffset)
      offset = Array.from(range.toString()).length
    } else {
      offset = Math.floor((line - box.top) / box.height * Array.from(block.text).length)
    }
  }
  return { blockId: block.id, offset: Math.min(offset, Array.from(block.text).length) }
}

function restore(node: HTMLElement, offset: number) {
  let y = node.getBoundingClientRect().top
  const walker = document.createTreeWalker(node, NodeFilter.SHOW_TEXT)
  for (let n = walker.nextNode(); n && offset > 0; n = walker.nextNode()) {
    const chars = Array.from(n.textContent || '')
    if (chars.length < offset) { offset -= chars.length; continue }
    const range = document.createRange()
    const start = chars.slice(0, offset).join('').length
    range.setStart(n, start)
    // At a soft wrap the collapsed caret can belong to the previous line.
    // Measure the actual character at the saved Unicode offset instead.
    range.setEnd(n, start + (chars[offset]?.length ?? 0))
    if (range.getClientRects().length) y = range.getBoundingClientRect().top
    break
  }
  window.scrollTo({ top: Math.max(0, scrollY + y - topLine()), behavior: 'instant' })
}

export function useScienceProgress(reading: Ref<ScienceReading|null>, unit: Ref<ReadingUnit|null>,
    mode: Ref<ReadingMode>, font: Ref<number>, actor: () => string|undefined) {
  const article = ref<HTMLElement>()
  const feedback = ref(''), failure = ref(''), conflict = ref(false)
  let generation = 0, ready = false, last = '', owner: string|undefined
  let timer: ReturnType<typeof setTimeout> | undefined
  let pending: Promise<void> | undefined
  function reset() {
    generation++
    clearTimeout(timer)
    ready = false
    owner = undefined
    pending = undefined
    last = feedback.value = failure.value = ''
    conflict.value = false
  }
  async function save(manual = false): Promise<void> {
    clearTimeout(timer)
    const ticket = generation
    if (pending) await pending
    if (ticket !== generation || !ready || conflict.value || owner !== actor() || !owner) return
    const r = reading.value, u = unit.value, el = article.value
    if (!r || !u || !el || !Number.isInteger(font.value) || font.value < 14 || font.value > 32) return
    const input = { editionId:r.edition.id, unitId:u.id, pageNumber:u.pageNumber,
      fontSize:font.value, readingMode:mode.value, ...readingPosition(el,u) }
    const signature = JSON.stringify(input)
    if (!manual && last === signature && !failure.value) return
    // Serialize writes for this edition. A conflict requires an explicit reload.
    if (pending) return save(manual)
    pending = scienceApi.saveProgress(r.resourceId,{...input,expectedVersion:r.progress?.lockVersion ?? 0},r.revisionId)
      .then(saved => {
        if (generation !== ticket || owner !== actor()) return
        r.progress = saved
        last = signature
        failure.value = ''
        feedback.value = manual ? '已保存阅读位置' : '阅读位置已自动保存'
      }).catch(e => {
        if (generation !== ticket) return
        conflict.value = e?.response?.status === 409
        feedback.value = ''
        failure.value = conflict.value ? '阅读进度已变化，请重新载入。' : '进度保存失败，' + errorMessage(e)
      }).finally(() => { if (generation === ticket) pending = undefined })
    await pending
  }
  function schedule() {
    if (!ready || failure.value) return
    clearTimeout(timer)
    timer = setTimeout(() => void save(), 700)
  }
  async function display(resume: boolean) {
    const ticket = ++generation
    owner = actor()
    ready = false
    clearTimeout(timer)
    await nextTick()
    if (resume && reading.value?.progress) await new Promise(resolve => requestAnimationFrame(resolve))
    if (ticket !== generation || !article.value) return
    const progress = resume && reading.value?.progress
    if (progress) {
      const node = progress.blockId && document.getElementById('block-' + progress.blockId)
      restore(node && article.value.contains(node) ? node : article.value, progress.offset ?? 0)
    } else if (!resume) restore(article.value,0)
    ready = true
    schedule()
  }
  function leave() { return save() }
  function hide() { if (document.hidden) void save() }
  watch(font,schedule)
  onMounted(() => {
    window.addEventListener('scroll',schedule,{passive:true})
    document.addEventListener('visibilitychange',hide)
  })
  onBeforeRouteLeave(leave)
  onBeforeRouteUpdate(leave)
  onBeforeUnmount(() => {
    window.removeEventListener('scroll',schedule)
    document.removeEventListener('visibilitychange',hide)
    reset()
  })
  return {article, feedback, failure, conflict, save, reset, display}
}
