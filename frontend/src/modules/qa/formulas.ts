import { api } from "../../shared/api/client";
import type { Envelope } from "../../shared/api/types";

export type Herb = { resourceId: string; revisionId: string; name: string };
export type HerbToken = {
  position: number;
  name: string;
  dose: string | null;
  state: "UNKNOWN" | "UNIQUE" | "AMBIGUOUS";
  options: Herb[];
};
export type ParsedHerbs = { fingerprint: string; items: HerbToken[] };
export type FormulaIngredient = {
  canRead: boolean;
  herb: Herb;
  role: string;
  doseText: string | null;
  evidence: {
    resourceId: string; revisionId: string; evidenceId: string; documentId: string;
    parseRunId: string; readingEditionId: string; segmentId: string | null;
    locator: { schemaVersion: 2; editionId: string; ranges: Array<{
      blockId: string; unitId: string; localId: string; start: number; end: number;
    }> };
    quoteText: string; quoteHash: string; titleSnapshot: string; sourceLockVersion: number;
  };
};
export type FormulaResult = {
  algorithm: "JACCARD_V1";
  items: HerbToken[];
  notice: string;
  candidates: Array<{
    resourceId: string; revisionId: string; name: string; score: number;
    matched: FormulaIngredient[]; missing: FormulaIngredient[]; extra: Herb[];
    explanation: string;
  }>;
};
export const formulaApi = {
  async parse(text: string) {
    return (await api.http.post<Envelope<ParsedHerbs>>("/qa/formulas/parse", { text })).data.data;
  },
  async match(text: string, parsed: ParsedHerbs, revisionIds: string[]) {
    if (revisionIds.length !== parsed.items.length ||
        parsed.items.some((item, i) => !item.options.some(h => h.revisionId === revisionIds[i]))) {
      throw new Error("请逐项确认药材");
    }
    return (await api.http.post<Envelope<FormulaResult>>("/qa/formulas/match", {
      text, fingerprint: parsed.fingerprint, revisionIds,
    })).data.data;
  },
};
