import { afterEach, expect, it, vi } from "vitest";
import { api } from "../../shared/api/client";
import { qaApi } from "./sessions";

afterEach(() => { vi.unstubAllGlobals(); api.setToken(null); });

function response(text: string) {
  const bytes = new TextEncoder().encode(text);
  vi.stubGlobal("fetch", async () => new Response(new ReadableStream({
    start(controller) {
      for (const byte of bytes) controller.enqueue(Uint8Array.of(byte));
      controller.close();
    },
  })));
  api.setToken("synthetic");
}
const delta = 'id: 1\nevent: delta\ndata: {"eventId":"1","data":{"text":"合成"}}\n\n';

it("decodes split UTF-8 and waits for terminal state", async () => {
  response(delta + 'id: 2\nevent: done\ndata: {"eventId":"2","data":{"status":"COMPLETED"}}\n\n');
  const receive = vi.fn();
  await qaApi.stream("1", receive, new AbortController().signal);
  expect(receive.mock.calls.map(([item]) => item.event)).toEqual(["delta", "done"]);
  expect(receive.mock.calls[0][0].data.text).toBe("合成");
});

it.each([delta, delta + delta])("rejects interrupted or replayed frames", async text => {
  response(text);
  await expect(qaApi.stream("1", vi.fn(), new AbortController().signal)).rejects.toThrow();
});
