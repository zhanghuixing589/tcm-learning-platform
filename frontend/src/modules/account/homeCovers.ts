import type { KnowledgeSummary } from '../knowledge/api';
import { herbImage } from '../knowledge/herbImages';

export interface HomeCover { src: string; alt: string; label: string }
const themes = {
  book: { src: '/images/home-covers/book.webp', alt: '古籍研读主题插画', label: '主题配图' },
  scroll: { src: '/images/home-covers/scroll.webp', alt: '古卷书案主题插画', label: '主题配图' },
  herbarium: { src: '/images/home-covers/herbarium.webp', alt: '本草植物主题插画', label: '主题配图' },
  mortar: { src: '/images/home-covers/mortar.webp', alt: '草本研钵主题插画', label: '主题配图' },
} satisfies Record<string, HomeCover>;
type Theme = keyof typeof themes;
const preference: Record<KnowledgeSummary['type'], Theme[]> = {
  CONCEPT: ['book', 'scroll', 'herbarium', 'mortar'],
  HERB: ['herbarium', 'mortar', 'book', 'scroll'],
  FORMULA: ['mortar', 'book', 'herbarium', 'scroll'],
  EFFECT: ['herbarium', 'book', 'mortar', 'scroll'],
  SYMPTOM: ['scroll', 'book', 'herbarium', 'mortar'],
  MERIDIAN: ['scroll', 'book', 'herbarium', 'mortar'],
};

// Covers are editorial imagery, not an invented API field or an identification photo.
// Sorting makes collision resolution independent of visual list order. The homepage
// contains at most four entries; reserve a different illustration for each missing image.
export function buildHomeCovers(items: KnowledgeSummary[]): Record<string, HomeCover> {
  const result: Record<string, HomeCover> = {}, used = new Set<Theme>();
  for (const item of [...items].sort((a,b) => a.id.localeCompare(b.id, 'en'))) {
    const image = herbImage({ type: item.type, canonicalName: item.canonicalName || '' });
    if (image) { result[item.id] = { ...image, label: '药材参考图' }; continue; }
    const candidates = preference[item.type] || preference.CONCEPT;
    const theme = candidates.find(key => !used.has(key)) || candidates[0];
    used.add(theme);
    result[item.id] = themes[theme];
  }
  return result;
}
