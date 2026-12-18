import { afterEach, expect, it, vi } from "vitest";
import { api } from "../../shared/api/client";
import { formulaApi, type ParsedHerbs } from "./formulas";

afterEach(() => vi.restoreAllMocks());
const parsed: ParsedHerbs = {
  fingerprint: "a".repeat(64), items: [{
    name: "同名", position: 0, dose: null, state: "AMBIGUOUS",
    options: ["1","2"].map(id => ({ resourceId: id, revisionId: id, name: "候选" + id })),
  }],
};
it("sends only the input, current fingerprint and explicitly chosen revision", async () => {
  const post = vi.spyOn(api.http, "post").mockResolvedValue({ data: { data: parsed } });
  expect(await formulaApi.parse("同名")).toEqual(parsed);
  expect(post).toHaveBeenCalledWith("/qa/formulas/parse", { text: "同名" });
  await formulaApi.match("同名", parsed, ["2"]);
  expect(post).toHaveBeenLastCalledWith("/qa/formulas/match", {
    text: "同名", fingerprint: parsed.fingerprint, revisionIds: ["2"],
  });
});
it("does not invent a default for ambiguous or unknown herbs", async () => {
  const post = vi.spyOn(api.http, "post");
  await expect(formulaApi.match("同名", parsed, [])).rejects.toThrow("逐项确认");
  await expect(formulaApi.match("同名", parsed, ["3"])).rejects.toThrow("逐项确认");
  expect(post).not.toHaveBeenCalled();
});
