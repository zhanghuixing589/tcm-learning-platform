import { api } from "../../shared/api/client";
import type { Envelope } from "../../shared/api/types";
import type { Post } from "../community/types";

export interface Pick {
  id: string;
  reason: string;
  post: Post;
}
function endpoint(item: Pick, action: string) {
  return "/recommendation-items/" + item.id + "/" + action;
}
export const recommendations = {
  async discover() {
    const response = await api.http.post<Envelope<{requestId:string;items:Pick[]}>>(
      "/recommendations", { requestKey: crypto.randomUUID() },
    );
    return response.data.data.items;
  },
  async record(item: Pick, action:"exposures"|"clicks"|"feedback") {
    await api.http.post(endpoint(item,action),{resourceId:item.post.id});
  },
  async restore(item: Pick) {
    await api.http.delete(endpoint(item,"feedback"),{data:{resourceId:item.post.id}});
  }
};
