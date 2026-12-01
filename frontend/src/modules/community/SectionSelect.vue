<script setup lang="ts">
import type { SectionGroup } from "./api";
import type { Section } from "./types";

defineProps<{
  groups: SectionGroup[];
  eligible: (section: Section) => boolean;
  emptyLabel: string;
  id?: string;
  disabled?: boolean;
  required?: boolean;
  emptyDisabled?: boolean;
  current?: { id: string; name: string } | null;
}>();
const model = defineModel<string>({ required: true });
</script>

<template>
  <select :id="id" v-model="model" class="community-section-select" :class="{ 'is-placeholder': !model }" :disabled="disabled" :required="required">
    <option value="" :disabled="emptyDisabled">{{ emptyLabel }}</option>
    <option v-if="current" :value="current.id">{{ current.name }}</option>
    <optgroup v-for="{ section, children } in groups" :key="section.id" :label="section.name">
      <option v-if="eligible(section) && section.id !== current?.id" :value="section.id">{{ section.name }}</option>
      <option v-for="child in children.filter(eligible).filter((child) => child.id !== current?.id)" :key="child.id" :value="child.id">
        {{ child.name }}
      </option>
    </optgroup>
  </select>
</template>

<style scoped>
select.community-section-select {
  appearance: none;
  box-sizing: border-box;
  width: 100%;
  min-width: 0;
  min-height: 46px;
  padding: 11px 44px 11px 14px;
  border: 1px solid #cddbcf;
  border-radius: 10px;
  background-color: #fbfcf8;
  background-image: url("data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg' width='20' height='20' viewBox='0 0 24 24' fill='none' stroke='%23577463' stroke-width='1.8' stroke-linecap='round' stroke-linejoin='round'%3E%3Cpath d='m7 10 5 5 5-5'/%3E%3C/svg%3E");
  background-repeat: no-repeat;
  background-position: right 13px center;
  color: #244b36;
  font: inherit;
  font-size: 14px;
  line-height: 1.5;
  cursor: pointer;
  transition: border-color 150ms ease, box-shadow 150ms ease;
}
select.community-section-select.is-placeholder { color: #6b7b70; }
select.community-section-select:not(:disabled):hover { border-color: #87a88f; }
select.community-section-select:focus-visible {
  outline: 2px solid #196b43;
  outline-offset: 2px;
  border-color: #196b43;
  box-shadow: 0 0 0 3px #e9f1e6;
}
select.community-section-select:disabled {
  background-color: #f1f3ef;
  color: #879087;
  cursor: not-allowed;
}
select.community-section-select :is(option, optgroup) { color: #244b36; background: #fff; }
@media (prefers-reduced-motion: reduce) {
  select.community-section-select { transition: none; }
}
</style>
