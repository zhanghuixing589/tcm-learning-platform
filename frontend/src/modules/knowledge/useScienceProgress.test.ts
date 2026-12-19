import { it, expect, vi, afterEach } from 'vitest'
import { readingPosition } from './useScienceProgress'
import type { ReadingUnit } from './readerApi'

afterEach(() => { vi.restoreAllMocks(); document.body.replaceChildren() })
it('saves a visible block with a Unicode code point offset', () => {
  const article = document.createElement('article')
  article.innerHTML = '<p data-block-id="7">第一段</p><p data-block-id="8">甲🌿乙</p>'
  document.body.append(article)
  const node = article.querySelectorAll('p')[1]
  vi.spyOn(node, 'getBoundingClientRect').mockReturnValue({top: 90,bottom: 150,height: 60} as DOMRect)
  const range = document.createRange()
  range.setStart(node.firstChild!, 3)
  range.collapse(true)
  const descriptor = Object.getOwnPropertyDescriptor(document,'caretRangeFromPoint')
  Object.defineProperty(document,'caretRangeFromPoint',{value:()=>range, configurable:true})
  try {
    expect(readingPosition(article,{blocks:[{id:'8',text:'甲🌿乙'}]} as ReadingUnit)).toEqual({blockId:'8',offset:2})
  } finally {
    if (descriptor) Object.defineProperty(document,'caretRangeFromPoint',descriptor)
    else Reflect.deleteProperty(document,'caretRangeFromPoint')
  }
})
it('keeps page-only progress free of text anchors', () => {
  expect(readingPosition(document.createElement('article'),{blocks:[]} as unknown as ReadingUnit)).toEqual({offset:0})
})

it('skips the paragraph hidden under the sticky reading controls', () => {
  const tools = document.createElement('div')
  tools.className = 'folio-tools'
  const article = document.createElement('article')
  article.innerHTML = '<p data-block-id="1">前文</p><p data-block-id="2">正文</p>'
  document.body.append(tools,article)
  vi.spyOn(tools,'getBoundingClientRect').mockReturnValue({height:55} as DOMRect)
  const [first,second] = article.querySelectorAll('p')
  vi.spyOn(first,'getBoundingClientRect').mockReturnValue({top:90,bottom:140} as DOMRect)
  vi.spyOn(second,'getBoundingClientRect').mockReturnValue({top:160,bottom:210} as DOMRect)
  expect(readingPosition(article,{blocks:[{id:'1',text:'前文'},{id:'2',text:'正文'}]} as ReadingUnit))
    .toEqual({blockId:'2',offset:0})
})
